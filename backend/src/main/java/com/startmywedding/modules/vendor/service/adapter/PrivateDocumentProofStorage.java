package com.startmywedding.modules.vendor.service.adapter;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.storage.PrivateDocumentStorage;
import com.startmywedding.common.storage.StoredDocument;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

/**
 * Saves vendor proof PDFs in KL's private document storage (SMW-91). Never public, never a URL.
 * Storage errors are not caught here: they reach GlobalExceptionHandler as they are.
 */
@Component
public class PrivateDocumentProofStorage implements ApplicationProofStorage {

    private final PrivateDocumentStorage documents;

    public PrivateDocumentProofStorage(PrivateDocumentStorage documents) {
        this.documents = documents;
    }

    @Override
    public String storePrivate(MultipartFile file) {
        // The PDF check already passed, so we send our own type, not the browser's
        try (InputStream in = file.getInputStream()) {
            return documents.save(in, MediaType.APPLICATION_PDF_VALUE, file.getOriginalFilename());
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the uploaded proof", ex);
        }
    }

    @Override
    public StoredDocument load(String key) {
        return documents.load(key);
    }

    @Override
    public void delete(String key) {
        documents.delete(key);
    }
}
