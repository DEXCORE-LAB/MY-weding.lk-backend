package com.startmywedding.modules.vendor.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.startmywedding.common.storage.FileStorageService;

/**
 * Deletes portfolio files (SMW-122). After a delete it runs only once the row is gone for good, so a failed
 * save never loses a photo. Never throws: a failed file delete only leaves an unused file behind.
 */
@Component
public class PortfolioFileCleaner {

    private static final Logger log = LoggerFactory.getLogger(PortfolioFileCleaner.class);

    private final FileStorageService fileStorageService;

    public PortfolioFileCleaner(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPhotoDeleted(PortfolioPhotoDeletedEvent event) {
        try {
            fileStorageService.delete(event.storageKey());
        } catch (RuntimeException ex) {
            // Photo id only (LP)
            log.warn("Could not delete the file of portfolio photo {}: {}", event.photoId(),
                    ex.getClass().getSimpleName());
        }
    }

    // An upload whose row was never saved: there is no photo id yet
    void deleteUnsaved(String key) {
        try {
            fileStorageService.delete(key);
        } catch (RuntimeException ex) {
            log.warn("Could not delete an unsaved portfolio file: {}", ex.getClass().getSimpleName());
        }
    }
}
