package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.startmywedding.common.exception.BadRequestException;

// Uses a JUnit temp folder
class LocalFileStorageServiceTest {

    @TempDir
    Path tempDir;

    private Path root;
    private LocalFileStorageService storage;

    @BeforeEach
    void setUp() {
        // One level down to catch writes outside it
        root = tempDir.resolve("uploads");
        storage = new LocalFileStorageService(root, "http://localhost:8081/", TestFiles.validator());
    }

    @Test
    void uploadSavesFileAndReturnsKey() throws IOException {
        String key = storage.upload(TestFiles.file("logo.png", "image/png", TestFiles.PNG), "gallery");

        assertThat(key).matches("gallery" + TestFiles.KEY_PATTERN_END + "\\.png");
        assertThat(Files.readAllBytes(root.resolve(key))).isEqualTo(TestFiles.PNG);
    }

    @Test
    void originalFileNameIsNeverUsed() throws IOException {
        String key = storage.upload(TestFiles.file("../../evil.jpg", "image/jpeg", TestFiles.JPEG), "gallery");

        assertThat(key).startsWith("gallery/").doesNotContain("evil").doesNotContain("..");
        assertThat(allFilesUnder(tempDir)).containsExactly(root.resolve(key));
    }

    @Test
    void extensionComesFromTheContent() {
        String key = storage.upload(TestFiles.file("cat.png", "image/png", TestFiles.JPEG), "gallery");

        assertThat(key).endsWith(".jpg");
    }

    @Test
    void nestedFolderWorks() {
        String key = storage.upload(TestFiles.file("a.webp", "image/webp", TestFiles.WEBP), "vendors/12/images");

        assertThat(key).matches("vendors/12/images" + TestFiles.KEY_PATTERN_END + "\\.webp");
        assertThat(root.resolve(key)).exists();
    }

    @Test
    void twoUploadsGetDifferentKeys() {
        String first = storage.upload(TestFiles.file("a.jpg", "image/jpeg", TestFiles.JPEG), "gallery");
        String second = storage.upload(TestFiles.file("a.jpg", "image/jpeg", TestFiles.JPEG), "gallery");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void invalidFileIsNotSaved() throws IOException {
        assertThatThrownBy(() -> storage.upload(TestFiles.file("a.jpg", "image/jpeg", TestFiles.TEXT), "gallery"))
                .isInstanceOf(BadRequestException.class);
        assertThat(allFilesUnder(tempDir)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "../gallery", "gallery/..", "/gallery", "gallery/", "Gallery", "a//b", "a\\b", "a.b" })
    void badFolderIsRejected(String folder) throws IOException {
        assertThatThrownBy(() -> storage.upload(TestFiles.file("a.jpg", "image/jpeg", TestFiles.JPEG), folder))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(allFilesUnder(tempDir)).isEmpty();
    }

    @Test
    void deleteRemovesTheFile() {
        String key = storage.upload(TestFiles.file("a.jpg", "image/jpeg", TestFiles.JPEG), "gallery");

        storage.delete(key);

        assertThat(root.resolve(key)).doesNotExist();
    }

    @Test
    void deletingAMissingFileIsFine() {
        assertThatCode(() -> storage.delete("gallery/3f2a1b4c-0000-4000-8000-000000000000.jpg"))
                .doesNotThrowAnyException();
    }

    @Test
    void getUrlPointsAtTheDevFilesPath() {
        String key = "gallery/3f2a1b4c-0000-4000-8000-000000000000.jpg";

        assertThat(storage.getUrl(key)).isEqualTo("http://localhost:8081/api/v1/dev-files/" + key);
    }

    @ParameterizedTest
    @ValueSource(strings = { "../secret.txt", "gallery/../../x.jpg", "/etc/passwd", "gallery/photo.jpg",
            "gallery\\3f2a1b4c-0000-4000-8000-000000000000.jpg" })
    void badKeyIsRejected(String key) {
        assertThatThrownBy(() -> storage.getUrl(key)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete(key)).isInstanceOf(IllegalArgumentException.class);
    }

    private static java.util.List<Path> allFilesUnder(Path dir) throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }
}
