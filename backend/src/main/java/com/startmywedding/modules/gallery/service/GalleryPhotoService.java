package com.startmywedding.modules.gallery.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.gallery.dto.response.GalleryPhotoResponse;

/**
 * Uploads and deletes a couple's gallery photos (SMW-137). No transaction here on purpose: the upload must
 * stay outside it, and the cleanup must run after a failed commit. GalleryPhotoWriter does the saving.
 */
@Service
public class GalleryPhotoService {

    static final String FOLDER = "gallery";

    private final FileStorageService fileStorageService;
    private final GalleryPhotoWriter writer;
    private final GalleryFileCleaner fileCleaner;

    public GalleryPhotoService(FileStorageService fileStorageService, GalleryPhotoWriter writer,
            GalleryFileCleaner fileCleaner) {
        this.fileStorageService = fileStorageService;
        this.writer = writer;
        this.fileCleaner = fileCleaner;
    }

    public GalleryPhotoResponse upload(Long coupleUserId, MultipartFile file) {
        writer.checkCanAdd(coupleUserId);
        // 400 for an empty file, a wrong type or over 5MB
        String key = fileStorageService.upload(file, FOLDER);
        try {
            Long id = writer.add(coupleUserId, key);
            return new GalleryPhotoResponse(id, fileStorageService.getUrl(key));
        } catch (RuntimeException ex) {
            // The rollback can't undo the upload
            fileCleaner.deleteQuietly(key);
            throw ex;
        }
    }

    // Only photos that no version uses
    public void delete(Long coupleUserId, Long photoId) {
        writer.delete(coupleUserId, photoId);
    }
}
