package com.startmywedding.modules.gallery.service;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.gallery.entity.GalleryPhoto;
import com.startmywedding.modules.gallery.entity.GalleryPost;
import com.startmywedding.modules.gallery.event.GalleryPhotosDeletedEvent;
import com.startmywedding.modules.gallery.repository.GalleryPhotoRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository;

/**
 * The database part of photo uploads and deletes (SMW-137), each in one transaction.
 */
@Service
@Transactional
public class GalleryPhotoWriter {

    // Enough for 10 in the public post and 10 in the waiting or rejected one. Unused uploads count too (LP)
    static final int MAX_STORED_PHOTOS = 20;

    private static final Logger log = LoggerFactory.getLogger(GalleryPhotoWriter.class);

    private final GalleryPostRepository postRepository;
    private final GalleryPostVersionRepository versionRepository;
    private final GalleryPhotoRepository photoRepository;
    private final ApplicationEventPublisher events;

    public GalleryPhotoWriter(GalleryPostRepository postRepository, GalleryPostVersionRepository versionRepository,
            GalleryPhotoRepository photoRepository, ApplicationEventPublisher events) {
        this.postRepository = postRepository;
        this.versionRepository = versionRepository;
        this.photoRepository = photoRepository;
        this.events = events;
    }

    // Quick check before the file is stored; add() checks again with the lock
    @Transactional(readOnly = true)
    public void checkCanAdd(Long coupleUserId) {
        postRepository.findByCoupleUserId(coupleUserId).ifPresent(this::checkLimit);
    }

    public Long add(Long coupleUserId, String storageKey) {
        // Also locks the row, so uploads at the same moment can't pass the limit together
        postRepository.createIfMissing(coupleUserId, Instant.now());
        GalleryPost post = postRepository.findByCoupleUserIdForUpdate(coupleUserId).orElseThrow();
        checkLimit(post);

        GalleryPhoto photo = new GalleryPhoto();
        photo.setPostId(post.getId());
        photo.setStorageKey(storageKey);
        Long id = photoRepository.saveAndFlush(photo).getId();
        log.info("Couple {} uploaded gallery photo {}", coupleUserId, id);
        return id;
    }

    public void delete(Long coupleUserId, Long photoId) {
        GalleryPost post = postRepository.findByCoupleUserIdForUpdate(coupleUserId)
                .orElseThrow(GalleryPhotoWriter::notFound);
        GalleryPhoto photo = photoRepository.findByIdAndPostId(photoId, post.getId())
                .orElseThrow(GalleryPhotoWriter::notFound);
        boolean inUse = versionRepository.findByPostId(post.getId()).stream()
                .anyMatch(version -> version.getPhotoIds().contains(photoId));
        if (inUse) {
            throw new DuplicateResourceException(GalleryErrorCodes.PHOTO_IN_USE_MESSAGE,
                    GalleryErrorCodes.GALLERY_PHOTO_IN_USE);
        }
        photoRepository.delete(photo);
        events.publishEvent(new GalleryPhotosDeletedEvent(List.of(photo.getStorageKey())));
        log.info("Couple {} deleted gallery photo {}", coupleUserId, photoId);
    }

    private void checkLimit(GalleryPost post) {
        if (photoRepository.countByPostId(post.getId()) >= MAX_STORED_PHOTOS) {
            throw new DuplicateResourceException(GalleryErrorCodes.PHOTO_LIMIT_MESSAGE,
                    GalleryErrorCodes.GALLERY_PHOTO_LIMIT);
        }
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(GalleryErrorCodes.PHOTO_NOT_FOUND);
    }
}
