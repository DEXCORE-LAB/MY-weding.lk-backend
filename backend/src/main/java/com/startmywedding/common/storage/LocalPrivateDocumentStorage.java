package com.startmywedding.common.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;

import com.startmywedding.common.exception.ResourceNotFoundException;

/**
 * Private documents in a local folder: <root>/<uuid> plus a small <uuid>.meta file.
 * The folder is created on the first save.
 */
public class LocalPrivateDocumentStorage implements PrivateDocumentStorage {

    static final String META_SUFFIX = ".meta";
    static final String DEFAULT_CONTENT_TYPE = MediaType.APPLICATION_OCTET_STREAM_VALUE;
    static final String NOT_FOUND = "Document not found";

    // A bare lowercase UUID, nothing else
    private static final Pattern KEY = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    private static final String META_CONTENT_TYPE = "contentType";
    private static final String META_ORIGINAL_NAME = "originalFileName";

    private final Path rootDir;

    public LocalPrivateDocumentStorage(Path rootDir) {
        this.rootDir = rootDir.toAbsolutePath().normalize();
    }

    @Override
    public String save(InputStream content, String contentType, String originalFileName) {
        if (content == null) {
            throw new IllegalArgumentException("Document content is required");
        }
        createRootDir();
        String key = UUID.randomUUID().toString();
        Path file = resolve(key);
        Path meta = resolve(key + META_SUFFIX);
        boolean saved = false;
        try {
            // Fails instead of overwriting
            Files.copy(content, file);
            writeMeta(meta, contentType, originalFileName);
            saved = true;
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not save private document", ex);
        } finally {
            if (!saved) {
                deleteQuietly(file);
                deleteQuietly(meta);
            }
        }
        return key;
    }

    @Override
    public StoredDocument load(String key) {
        checkKey(key);
        Path file = resolve(key);
        if (!Files.isRegularFile(file)) {
            throw new ResourceNotFoundException(NOT_FOUND);
        }
        long size;
        try {
            size = Files.size(file);
        } catch (NoSuchFileException ex) {
            // Deleted between the check and now
            throw new ResourceNotFoundException(NOT_FOUND);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read private document", ex);
        }
        Properties meta = readMeta(resolve(key + META_SUFFIX));
        String contentType = meta.getProperty(META_CONTENT_TYPE);
        return new StoredDocument(new FileSystemResource(file),
                StringUtils.hasText(contentType) ? contentType : DEFAULT_CONTENT_TYPE,
                size,
                meta.getProperty(META_ORIGINAL_NAME));
    }

    @Override
    public void delete(String key) {
        checkKey(key);
        try {
            Files.deleteIfExists(resolve(key));
            Files.deleteIfExists(resolve(key + META_SUFFIX));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete private document", ex);
        }
    }

    // Keys come from our DB, so a bad one is a bug (500). The key itself isn't logged
    static void checkKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid private document key");
        }
    }

    private void createRootDir() {
        try {
            Files.createDirectories(rootDir);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not create the private documents folder " + rootDir
                    + ". Check app.private-documents.root-dir and that the app can write there.", ex);
        }
    }

    // Second safety net after the key check: stay inside the root folder
    private Path resolve(String fileName) {
        Path path = rootDir.resolve(fileName).normalize();
        if (!path.startsWith(rootDir) || path.equals(rootDir)) {
            throw new IllegalArgumentException("Invalid private document key");
        }
        return path;
    }

    private static void writeMeta(Path meta, String contentType, String originalFileName) throws IOException {
        Properties properties = new Properties();
        properties.setProperty(META_CONTENT_TYPE,
                StringUtils.hasText(contentType) ? contentType : DEFAULT_CONTENT_TYPE);
        // Only kept as information, never used for a path
        if (originalFileName != null) {
            properties.setProperty(META_ORIGINAL_NAME, originalFileName);
        }
        try (OutputStream out = Files.newOutputStream(meta, StandardOpenOption.CREATE_NEW)) {
            properties.store(out, null);
        }
    }

    // Missing .meta is fine: defaults are used
    private static Properties readMeta(Path meta) {
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(meta)) {
            properties.load(in);
        } catch (NoSuchFileException ex) {
            return properties;
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read private document details", ex);
        }
        return properties;
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // The original error matters more
        }
    }
}
