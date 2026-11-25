package com.startmywedding.common.storage;

import org.springframework.web.multipart.MultipartFile;

// Shared file storage. Save the key, never the URL
public interface FileStorageService {

    // Returns the key to save, e.g. gallery/<uuid>.jpg
    String upload(MultipartFile file, String folder);

    // No error if it's already gone
    void delete(String key);

    // Expires on S3, so don't store it
    String getUrl(String key);
}
