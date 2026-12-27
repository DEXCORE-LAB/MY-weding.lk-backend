package com.startmywedding.modules.gallery.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.gallery.dto.response.AdminGallerySubmissionResponse;
import com.startmywedding.modules.gallery.dto.response.AdminGallerySubmissionSummaryResponse;
import com.startmywedding.modules.gallery.entity.GalleryPhoto;
import com.startmywedding.modules.gallery.entity.GalleryPostVersion;
import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;
import com.startmywedding.modules.gallery.event.GalleryPhotosDeletedEvent;
import com.startmywedding.modules.gallery.mapper.GalleryMapper;
import com.startmywedding.modules.gallery.repository.GalleryPhotoRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository;

/**
 * Admin review of gallery posts (SMW-137). It has no role check of its own: only call it from
 * /api/v1/admin/** endpoints. Logs have ids only.
 */
@Service
public class GalleryReviewService {

    private static final Logger log = LoggerFactory.getLogger(GalleryReviewService.class);
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final GalleryPostRepository postRepository;
    private final GalleryPostVersionRepository versionRepository;
    private final GalleryPhotoRepository photoRepository;
    private final GalleryCovers covers;
    private final FileStorageService fileStorageService;
    private final ApplicationEventPublisher events;

    public GalleryReviewService(GalleryPostRepository postRepository, GalleryPostVersionRepository versionRepository,
            GalleryPhotoRepository photoRepository, GalleryCovers covers, FileStorageService fileStorageService,
            ApplicationEventPublisher events) {
        this.postRepository = postRepository;
        this.versionRepository = versionRepository;
        this.photoRepository = photoRepository;
        this.covers = covers;
        this.fileStorageService = fileStorageService;
        this.events = events;
    }

    // A null status means all; page and size limits are checked by the controller
    @Transactional(readOnly = true)
    public PageResponse<AdminGallerySubmissionSummaryResponse> list(GalleryVersionStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, NEWEST_FIRST);
        Page<GalleryPostVersion> versions = status == null
                ? versionRepository.findAll(pageable)
                : versionRepository.findByStatus(status, pageable);
        Map<Long, String> coverUrls = covers.urls(versions.getContent());
        return PageResponse.from(versions.map(v -> new AdminGallerySubmissionSummaryResponse(v.getId(), v.getStatus(),
                v.getBrideName(), v.getGroomName(), v.getWeddingDate(), v.getDistrict(), v.getStyle(),
                coverUrls.get(v.getId()), v.getCreatedAt())));
    }

    @Transactional(readOnly = true)
    public AdminGallerySubmissionResponse get(Long submissionId) {
        return toResponse(versionRepository.findById(submissionId).orElseThrow(GalleryReviewService::notFound));
    }

    /**
     * Makes the submission public. It replaces the version that was public until now.
     * READ_COMMITTED: finding the post comes before the lock, and MySQL's default would then keep showing the
     * data from before the wait, so a second admin wouldn't see the first one's review.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AdminGallerySubmissionResponse approve(Long adminId, Long submissionId) {
        GalleryPostVersion submission = lockPending(submissionId);
        findPublished(submission).ifPresent(old -> {
            List<Long> unused = old.getPhotoIds().stream()
                    .filter(id -> !submission.getPhotoIds().contains(id))
                    .toList();
            versionRepository.delete(old);
            // Now, or the unique key would refuse a second approved version
            versionRepository.flush();
            deletePhotos(unused);
        });
        review(submission, GalleryVersionStatus.APPROVED, null, adminId);
        return toResponse(submission);
    }

    // The public version, if any, stays as it is. READ_COMMITTED: see approve
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AdminGallerySubmissionResponse reject(Long adminId, Long submissionId, String reason) {
        GalleryPostVersion submission = lockPending(submissionId);
        review(submission, GalleryVersionStatus.REJECTED, reason.strip(), adminId);
        return toResponse(submission);
    }

    // Locks the post, so reviews, couple edits and deletes wait for each other, then reads the version
    private GalleryPostVersion lockPending(Long submissionId) {
        Long postId = versionRepository.findPostId(submissionId).orElseThrow(GalleryReviewService::notFound);
        postRepository.findByIdForUpdate(postId).orElseThrow(GalleryReviewService::notFound);
        // Gone when the couple edited or deleted the post meanwhile
        GalleryPostVersion submission = versionRepository.findById(submissionId)
                .orElseThrow(GalleryReviewService::notFound);
        if (submission.getStatus() != GalleryVersionStatus.PENDING) {
            throw new DuplicateResourceException(GalleryErrorCodes.ALREADY_REVIEWED_MESSAGE,
                    GalleryErrorCodes.GALLERY_ALREADY_REVIEWED);
        }
        return submission;
    }

    private void review(GalleryPostVersion submission, GalleryVersionStatus status, String reason, Long adminId) {
        submission.setStatus(status);
        submission.setRejectReason(reason);
        submission.setReviewedByUserId(adminId);
        submission.setReviewedAt(Instant.now());
        versionRepository.flush();
        log.info("Admin {} set gallery version {} of post {} to {}", adminId, submission.getId(),
                submission.getPostId(), status);
    }

    // Rows now, files after the commit (GalleryFileCleaner)
    private void deletePhotos(List<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        List<GalleryPhoto> photos = photoRepository.findAllById(ids);
        photoRepository.deleteAll(photos);
        events.publishEvent(new GalleryPhotosDeletedEvent(
                photos.stream().map(GalleryPhoto::getStorageKey).toList()));
    }

    private Optional<GalleryPostVersion> findPublished(GalleryPostVersion submission) {
        return versionRepository.findByPostIdAndStatus(submission.getPostId(), GalleryVersionStatus.APPROVED)
                .filter(version -> !version.getId().equals(submission.getId()));
    }

    private AdminGallerySubmissionResponse toResponse(GalleryPostVersion submission) {
        Map<Long, GalleryPhoto> photos = photoRepository.findByPostId(submission.getPostId()).stream()
                .collect(Collectors.toMap(GalleryPhoto::getId, Function.identity()));
        return new AdminGallerySubmissionResponse(GalleryMapper.toVersion(submission, photos, fileStorageService),
                submission.getReviewedAt(),
                findPublished(submission)
                        .map(version -> GalleryMapper.toVersion(version, photos, fileStorageService))
                        .orElse(null));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(GalleryErrorCodes.SUBMISSION_NOT_FOUND);
    }
}
