package com.startmywedding.common.storage;

import org.springframework.core.io.Resource;

// A loaded private document. Opening content gives a stream the reader must close
public record StoredDocument(
        Resource content,
        String contentType,
        long size,
        String originalFileName) {
}
