package com.startmywedding.common.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.exception.BadRequestException;

// Checks uploads before they're stored
public class FileValidator {

    private final DataSize maxFileSize;
    private final List<AllowedFileType> allowedTypes;

    public FileValidator(StorageProperties properties) {
        this.maxFileSize = properties.maxFileSize();
        this.allowedTypes = properties.allowedTypes();
    }

    // Bytes plus the detected type
    public record ValidatedFile(byte[] content, AllowedFileType type) {
    }

    public ValidatedFile validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("File is empty");
        }
        if (file.getSize() > maxFileSize.toBytes()) {
            throw new BadRequestException("File is too large. Maximum size is " + readable(maxFileSize));
        }
        byte[] content = readBytes(file);
        // Names and browser types are easy to fake
        AllowedFileType type = AllowedFileType.detect(content)
                .filter(allowedTypes::contains)
                .orElseThrow(() -> new BadRequestException("Only " + allowedLabels() + " images are allowed"));
        return new ValidatedFile(content, type);
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            // Server problem, not the user's
            throw new UncheckedIOException("Could not read the uploaded file", ex);
        }
    }

    // "JPEG, PNG or WebP"
    private String allowedLabels() {
        List<String> labels = allowedTypes.stream().map(AllowedFileType::label).toList();
        if (labels.size() == 1) {
            return labels.get(0);
        }
        return labels.subList(0, labels.size() - 1).stream().collect(Collectors.joining(", "))
                + " or " + labels.get(labels.size() - 1);
    }

    // 5MB instead of 5242880B
    static String readable(DataSize size) {
        long bytes = size.toBytes();
        if (bytes % DataSize.ofMegabytes(1).toBytes() == 0) {
            return size.toMegabytes() + "MB";
        }
        if (bytes % DataSize.ofKilobytes(1).toBytes() == 0) {
            return size.toKilobytes() + "KB";
        }
        return bytes + "B";
    }
}
