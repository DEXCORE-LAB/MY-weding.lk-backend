package com.startmywedding.common.storage;

import java.util.Arrays;
import java.util.Optional;

// Allowed image types, detected by their first bytes
public enum AllowedFileType {

    JPEG("JPEG", ".jpg", "image/jpeg"),
    PNG("PNG", ".png", "image/png"),
    WEBP("WebP", ".webp", "image/webp");

    private static final byte[] JPEG_START = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
    private static final byte[] PNG_START = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };
    private static final byte[] RIFF = { 'R', 'I', 'F', 'F' };
    private static final byte[] WEBP_MARK = { 'W', 'E', 'B', 'P' };

    private final String label;
    private final String extension;
    private final String mimeType;

    AllowedFileType(String label, String extension, String mimeType) {
        this.label = label;
        this.extension = extension;
        this.mimeType = mimeType;
    }

    public String label() {
        return label;
    }

    public String extension() {
        return extension;
    }

    public String mimeType() {
        return mimeType;
    }

    // Empty if it's not one of ours
    public static Optional<AllowedFileType> detect(byte[] content) {
        if (startsWith(content, 0, JPEG_START)) {
            return Optional.of(JPEG);
        }
        if (startsWith(content, 0, PNG_START)) {
            return Optional.of(PNG);
        }
        // WebP = "RIFF", 4 size bytes, then "WEBP"
        if (startsWith(content, 0, RIFF) && startsWith(content, 8, WEBP_MARK)) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] content, int offset, byte[] expected) {
        if (content == null || content.length < offset + expected.length) {
            return false;
        }
        return Arrays.equals(content, offset, offset + expected.length, expected, 0, expected.length);
    }
}
