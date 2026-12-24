package com.startmywedding.modules.gallery.service;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.gallery.dto.response.GalleryPostDetailResponse;
import com.startmywedding.modules.gallery.dto.response.GalleryPostSummaryResponse;
import com.startmywedding.modules.gallery.entity.GalleryPhoto;
import com.startmywedding.modules.gallery.entity.GalleryPostVersion;
import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;
import com.startmywedding.modules.gallery.repository.GalleryPhotoRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository;

/**
 * The public gallery (SMW-137). Reads only APPROVED versions: waiting and rejected content must never get out.
 */
@Service
@Transactional(readOnly = true)
public class GalleryQueryService {

    private static final Sort LATEST_APPROVED_FIRST = Sort.by(Sort.Direction.DESC, "reviewedAt", "id");

    private final GalleryPostVersionRepository versionRepository;
    private final GalleryPhotoRepository photoRepository;
    private final GalleryCovers covers;
    private final FileStorageService fileStorageService;

    public GalleryQueryService(GalleryPostVersionRepository versionRepository,
            GalleryPhotoRepository photoRepository, GalleryCovers covers, FileStorageService fileStorageService) {
        this.versionRepository = versionRepository;
        this.photoRepository = photoRepository;
        this.covers = covers;
        this.fileStorageService = fileStorageService;
    }

    public PageResponse<GalleryPostSummaryResponse> list(int page, int size) {
        Page<GalleryPostVersion> versions = versionRepository.findByStatus(GalleryVersionStatus.APPROVED,
                PageRequest.of(page, size, LATEST_APPROVED_FIRST));
        Map<Long, String> coverUrls = covers.urls(versions.getContent());
        // The post's id, not the version's: it stays the same after an edit
        return PageResponse.from(versions.map(v -> new GalleryPostSummaryResponse(v.getPostId(), v.getBrideName(),
                v.getGroomName(), v.getWeddingDate(), v.getDistrict(), v.getStyle(), coverUrls.get(v.getId()))));
    }

    public GalleryPostDetailResponse get(Long postId) {
        GalleryPostVersion version = versionRepository.findByPostIdAndStatus(postId, GalleryVersionStatus.APPROVED)
                .orElseThrow(() -> new ResourceNotFoundException(GalleryErrorCodes.PUBLIC_POST_NOT_FOUND));
        Map<Long, GalleryPhoto> photos = photoRepository.findAllById(version.getPhotoIds()).stream()
                .collect(Collectors.toMap(GalleryPhoto::getId, Function.identity()));
        return new GalleryPostDetailResponse(postId, version.getBrideName(), version.getGroomName(),
                version.getWeddingDate(), version.getDistrict(), version.getStyle(), version.getStory(),
                version.getPhotoIds().stream()
                        .map(id -> fileStorageService.getUrl(photos.get(id).getStorageKey()))
                        .toList());
    }
}
