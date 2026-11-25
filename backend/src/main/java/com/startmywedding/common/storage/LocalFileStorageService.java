package com.startmywedding.common.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.storage.FileValidator.ValidatedFile;

// Dev storage: files go in a local folder, no AWS needed
public class LocalFileStorageService implements FileStorageService {

    public static final String URL_PATH = "/api/v1/dev-files/";

    private final Path rootDir;
    private final String baseUrl;
    private final FileValidator validator;

    public LocalFileStorageService(Path rootDir, String baseUrl, FileValidator validator) {
        this.rootDir = rootDir.toAbsolutePath().normalize();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.validator = validator;
    }

    @Override
    public String upload(MultipartFile file, String folder) {
        ValidatedFile validated = validator.validate(file);
        String key = StorageKeys.newKey(folder, validated.type());
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            // Never overwrite
            Files.write(target, validated.content(), StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not save file " + key, ex);
        }
        return key;
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete file " + key, ex);
        }
    }

    @Override
    public String getUrl(String key) {
        StorageKeys.checkKey(key);
        return baseUrl + URL_PATH + key;
    }

    // Keep the path inside the root folder
    private Path resolve(String key) {
        StorageKeys.checkKey(key);
        Path path = rootDir.resolve(key).normalize();
        if (!path.startsWith(rootDir)) {
            throw new IllegalArgumentException("Invalid storage key: " + key);
        }
        return path;
    }
}
