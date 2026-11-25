package com.startmywedding.common.storage;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

// Fake files: only the first bytes matter
final class TestFiles {

    static final byte[] JPEG = withPadding((byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0);
    static final byte[] PNG = withPadding((byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n');
    static final byte[] WEBP = withPadding('R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'E', 'B', 'P');
    static final byte[] GIF = withPadding('G', 'I', 'F', '8', '9', 'a');
    // RIFF, but WAV not WebP
    static final byte[] WAV = withPadding('R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'A', 'V', 'E');
    static final byte[] TEXT = "just some text, not an image".getBytes(StandardCharsets.UTF_8);

    // Regex for the /<uuid> part of a key
    static final String KEY_PATTERN_END = "/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private TestFiles() {
    }

    static MockMultipartFile file(String originalName, String browserContentType, byte[] content) {
        return new MockMultipartFile("file", originalName, browserContentType, content);
    }

    static StorageProperties properties(DataSize maxFileSize, List<AllowedFileType> allowedTypes) {
        return new StorageProperties("local", maxFileSize, allowedTypes,
                new StorageProperties.Local("uploads", "http://localhost:8080"),
                new StorageProperties.S3("test-bucket", "ap-south-1", "test-id", "test-secret", Duration.ofMinutes(60)));
    }

    static FileValidator validator() {
        return new FileValidator(properties(DataSize.ofMegabytes(5), List.of(AllowedFileType.values())));
    }

    private static byte[] withPadding(int... start) {
        byte[] bytes = new byte[64];
        for (int i = 0; i < start.length; i++) {
            bytes[i] = (byte) start[i];
        }
        return bytes;
    }
}
