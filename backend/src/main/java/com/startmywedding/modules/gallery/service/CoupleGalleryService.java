package com.startmywedding.modules.gallery.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.booking.service.BookingDirectory;
import com.startmywedding.modules.gallery.dto.request.GalleryPostRequest;
import com.startmywedding.modules.gallery.dto.response.CoupleGalleryPostResponse;
import com.startmywedding.modules.gallery.dto.response.GalleryPhotoResponse;
import com.startmywedding.modules.gallery.entity.GalleryPhoto;
import com.startmywedding.modules.gallery.entity.GalleryPost;
import com.startmywedding.modules.gallery.entity.GalleryPostVersion;
import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;
import com.startmywedding.modules.gallery.entity.WeddingStyle;
import com.startmywedding.modules.gallery.event.GalleryPhotosDeletedEvent;
import com.startmywedding.modules.gallery.repository.GalleryPhotoRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.service.UserService;

/**
 * The couple's own gallery post (SMW-137): one per couple, and every save waits for an admin.
 * The approved version stays public until an admin approves a newer one or the couple deletes the post.
 */
@Service
@Transactional
public class CoupleGalleryService {

    private static final Logger log = LoggerFactory.getLogger(CoupleGalleryService.class);

    private final GalleryPostRepository postRepository;
    private final GalleryPostVersionRepository versionRepository;
    private final GalleryPhotoRepository photoRepository;
    private final BookingDirectory bookingDirectory;
    private final WeddingDetailsService weddingDetailsService;
    private final UserService userService;
    private final FileStorageService fileStorageService;
    private final ApplicationEventPublisher events;

    public CoupleGalleryService(GalleryPostRepository postRepository,
            GalleryPostVersionRepository versionRepository, GalleryPhotoRepository photoRepository,
            BookingDirectory bookingDirectory, WeddingDetailsService weddingDetailsService,
            UserService userService, FileStorageService fileStorageService, ApplicationEventPublisher events) {
        this.postRepository = postRepository;
        this.versionRepository = versionRepository;
        this.photoRepository = photoRepository;
        this.bookingDirectory = bookingDirectory;
        this.weddingDetailsService = weddingDetailsService;
        this.userService = userService;
        this.fileStorageService = fileStorageService;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public CoupleGalleryPostResponse get(Long coupleUserId) {
        Optional<Blocked> blocked = findBlocked(coupleUserId, wedding(coupleUserId), names(coupleUserId));
        GalleryPost post = postRepository.findByCoupleUserId(coupleUserId).orElse(null);
        return toResponse(post, blocked.orElse(null));
    }

    /**
     * Creates or edits the post. Always a new PENDING version; it replaces one that was waiting or rejected.
     */
    public CoupleGalleryPostResponse save(Long coupleUserId, GalleryPostRequest request) {
        // Locked first, so two saves, an upload or a delete at the same moment wait for each other
        postRepository.createIfMissing(coupleUserId, Instant.now());
        GalleryPost post = postRepository.findByCoupleUserIdForUpdate(coupleUserId).orElseThrow();

        WeddingDetailsResponse wedding = wedding(coupleUserId);
        CoupleNames names = names(coupleUserId);
        findBlocked(coupleUserId, wedding, names).ifPresent(blocked -> {
            throw new DuplicateResourceException(blocked.message(), blocked.code());
        });

        List<GalleryPhoto> photos = photoRepository.findByPostId(post.getId());
        checkPhotos(request.photoIds(), photos);

        List<GalleryPostVersion> versions = versionRepository.findByPostId(post.getId());
        findVersion(versions, false).ifPresent(old -> {
            versionRepository.delete(old);
            // Now, or the unique key would refuse the new one
            versionRepository.flush();
        });

        GalleryPostVersion version = new GalleryPostVersion();
        version.setPostId(post.getId());
        version.setBrideName(names.brideName());
        version.setGroomName(names.groomName());
        version.setWeddingDate(wedding.weddingDate());
        version.setDistrict(wedding.district());
        version.setStyle(WeddingStyle.valueOf(request.style()));
        version.setStory(request.story().strip());
        version.getPhotoIds().addAll(request.photoIds());
        versionRepository.saveAndFlush(version);

        Set<Long> used = new HashSet<>(request.photoIds());
        findVersion(versions, true).ifPresent(published -> used.addAll(published.getPhotoIds()));
        deletePhotos(photos.stream().filter(photo -> !used.contains(photo.getId())).toList());

        log.info("Couple {} submitted gallery version {} of post {}", coupleUserId, version.getId(), post.getId());
        return toResponse(post, null);
    }

    // At once, without a review. Also removes a waiting edit and every uploaded photo
    public void delete(Long coupleUserId) {
        GalleryPost post = postRepository.findByCoupleUserIdForUpdate(coupleUserId)
                .filter(found -> !versionRepository.findByPostId(found.getId()).isEmpty())
                .orElseThrow(() -> new ResourceNotFoundException(GalleryErrorCodes.POST_NOT_FOUND));
        List<String> keys = photoRepository.findByPostId(post.getId()).stream()
                .map(GalleryPhoto::getStorageKey)
                .toList();
        postRepository.deleteWithContent(post.getId());
        events.publishEvent(new GalleryPhotosDeletedEvent(keys));
        log.info("Couple {} deleted gallery post {}", coupleUserId, post.getId());
    }

    // Why a couple can't post or edit now; the same rules for GET and PUT
    private record Blocked(String code, String message) {
    }

    private Optional<Blocked> findBlocked(Long coupleUserId, WeddingDetailsResponse wedding, CoupleNames names) {
        if (!bookingDirectory.hasBooking(coupleUserId)) {
            return Optional.of(new Blocked(GalleryErrorCodes.GALLERY_BOOKING_REQUIRED,
                    GalleryErrorCodes.BOOKING_REQUIRED_MESSAGE));
        }
        if (wedding.weddingDate() == null || wedding.district() == null) {
            return Optional.of(new Blocked(GalleryErrorCodes.GALLERY_WEDDING_DETAILS_REQUIRED,
                    GalleryErrorCodes.WEDDING_DETAILS_REQUIRED_MESSAGE));
        }
        if (names.brideName() == null || names.groomName() == null) {
            return Optional.of(new Blocked(GalleryErrorCodes.GALLERY_NAMES_REQUIRED,
                    GalleryErrorCodes.NAMES_REQUIRED_MESSAGE));
        }
        return Optional.empty();
    }

    private WeddingDetailsResponse wedding(Long coupleUserId) {
        return weddingDetailsService.get(coupleUserId);
    }

    private CoupleNames names(Long coupleUserId) {
        return userService.findCoupleNames(coupleUserId).orElseGet(() -> new CoupleNames(null, null));
    }

    // Every id is one of this couple's photos, and none is listed twice
    private static void checkPhotos(List<Long> photoIds, List<GalleryPhoto> photos) {
        Set<Long> own = photos.stream().map(GalleryPhoto::getId).collect(Collectors.toSet());
        Set<Long> chosen = new HashSet<>(photoIds);
        if (chosen.size() != photoIds.size() || !own.containsAll(chosen)) {
            throw new BadRequestException(GalleryErrorCodes.PHOTO_INVALID_MESSAGE,
                    GalleryErrorCodes.GALLERY_PHOTO_INVALID);
        }
    }

    // Rows now, files after the commit (GalleryFileCleaner)
    private void deletePhotos(List<GalleryPhoto> photos) {
        if (photos.isEmpty()) {
            return;
        }
        photoRepository.deleteAll(photos);
        events.publishEvent(new GalleryPhotosDeletedEvent(
                photos.stream().map(GalleryPhoto::getStorageKey).toList()));
    }

    // published = true: the APPROVED version; false: the waiting or rejected one
    private static Optional<GalleryPostVersion> findVersion(List<GalleryPostVersion> versions, boolean published) {
        return versions.stream()
                .filter(version -> (version.getStatus() == GalleryVersionStatus.APPROVED) == published)
                .findFirst();
    }

    private CoupleGalleryPostResponse toResponse(GalleryPost post, Blocked blocked) {
        boolean canPost = blocked == null;
        String reason = canPost ? null : blocked.code();
        if (post == null) {
            return new CoupleGalleryPostResponse(null, canPost, reason, null, null, List.of());
        }
        List<GalleryPostVersion> versions = versionRepository.findByPostId(post.getId());
        Map<Long, GalleryPhoto> photos = photoRepository.findByPostId(post.getId()).stream()
                .collect(Collectors.toMap(GalleryPhoto::getId, Function.identity()));
        Optional<GalleryPostVersion> published = findVersion(versions, true);
        // The id is for the public link, which is 404 until a version is approved (LP)
        return new CoupleGalleryPostResponse(published.isPresent() ? post.getId() : null, canPost, reason,
                published.map(version -> toVersion(version, photos)).orElse(null),
                findVersion(versions, false).map(version -> toVersion(version, photos)).orElse(null),
                unusedPhotos(versions, photos));
    }

    // Uploaded but in no version, e.g. when the couple left the page before saving
    private List<GalleryPhotoResponse> unusedPhotos(List<GalleryPostVersion> versions,
            Map<Long, GalleryPhoto> photos) {
        Set<Long> used = versions.stream()
                .flatMap(version -> version.getPhotoIds().stream())
                .collect(Collectors.toSet());
        return photos.values().stream()
                .filter(photo -> !used.contains(photo.getId()))
                .sorted(Comparator.comparing(GalleryPhoto::getId))
                .map(this::toPhoto)
                .toList();
    }

    private GalleryPhotoResponse toPhoto(GalleryPhoto photo) {
        return new GalleryPhotoResponse(photo.getId(), fileStorageService.getUrl(photo.getStorageKey()));
    }

    private CoupleGalleryPostResponse.Version toVersion(GalleryPostVersion version, Map<Long, GalleryPhoto> photos) {
        return new CoupleGalleryPostResponse.Version(version.getId(), version.getStatus(), version.getBrideName(),
                version.getGroomName(), version.getWeddingDate(), version.getDistrict(), version.getStyle(),
                version.getStory(),
                version.getPhotoIds().stream()
                        .map(id -> toPhoto(photos.get(id)))
                        .toList(),
                version.getCreatedAt(), version.getRejectReason());
    }
}
