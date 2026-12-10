package com.startmywedding.modules.vendor.service.port;

import org.springframework.web.multipart.MultipartFile;

/**
 * Private storage for application proof PDFs (SMW-96). The real adapter uses KL's SMW-91 upload (step 5b).
 * Never the public FileStorageService.
 */
public interface ApplicationProofStorage {

    // Saves privately and returns an opaque key (max 255 chars); never build or parse it
    String storePrivate(MultipartFile file);

    // Safe if the file is already gone
    void delete(String key);
}
