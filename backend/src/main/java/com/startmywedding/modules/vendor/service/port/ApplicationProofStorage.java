package com.startmywedding.modules.vendor.service.port;

import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.storage.StoredDocument;

/**
 * Private storage for application proof PDFs (SMW-96). The real adapter uses KL's SMW-91 upload (step 5b).
 * Never the public FileStorageService.
 */
public interface ApplicationProofStorage {

    // Saves privately and returns an opaque key (max 255 chars); never build or parse it
    String storePrivate(MultipartFile file);

    // For the admin review (SMW-105). Missing file: ResourceNotFoundException (404)
    StoredDocument load(String key);

    // Safe if the file is already gone
    void delete(String key);
}
