package com.startmywedding.modules.vendor.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.springframework.web.multipart.MultipartFile;

// Checks a file really is a PDF by its first bytes; content type and file name can be faked
public final class PdfSignature {

    private static final byte[] PDF_START = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private PdfSignature() {
    }

    public static boolean isPdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return false;
        }
        try (InputStream in = file.getInputStream()) {
            return Arrays.equals(in.readNBytes(PDF_START.length), PDF_START);
        } catch (IOException ex) {
            // A read failure is our problem, not a fake file
            throw new UncheckedIOException("Could not read the uploaded file", ex);
        }
    }
}
