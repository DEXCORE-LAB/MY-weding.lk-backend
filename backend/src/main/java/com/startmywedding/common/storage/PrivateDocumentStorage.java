package com.startmywedding.common.storage;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

/**
 * Private documents (e.g. vendor proof PDFs): never served over HTTP and never given a URL.
 * Callers check file type and size before saving. Never use the public FileStorageService for these.
 */
public interface PrivateDocumentStorage {

    // Returns an opaque key to save in the DB; the caller closes the stream
    String save(InputStream content, String contentType, String originalFileName);

    default String save(byte[] content, String contentType, String originalFileName) {
        if (content == null) {
            throw new IllegalArgumentException("Document content is required");
        }
        return save(new ByteArrayInputStream(content), contentType, originalFileName);
    }

    // Unknown key → ResourceNotFoundException
    StoredDocument load(String key);

    // No error if it's already gone
    void delete(String key);
}
