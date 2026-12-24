package com.startmywedding.modules.gallery.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.gallery.event.GalleryPhotosDeletedEvent;

/**
 * Deletes photo files (SMW-137). Runs only after the commit, so a failed save never loses photos (LP).
 * Never throws: the change is already saved, and a failed delete only leaves an unused file.
 */
@Component
public class GalleryFileCleaner {

    private static final Logger log = LoggerFactory.getLogger(GalleryFileCleaner.class);

    private final FileStorageService fileStorageService;

    public GalleryFileCleaner(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPhotosDeleted(GalleryPhotosDeletedEvent event) {
        event.storageKeys().forEach(this::deleteQuietly);
    }

    void deleteQuietly(String key) {
        try {
            fileStorageService.delete(key);
        } catch (RuntimeException ex) {
            log.warn("Could not delete gallery file {}: {}", key, ex.getClass().getSimpleName());
        }
    }
}
