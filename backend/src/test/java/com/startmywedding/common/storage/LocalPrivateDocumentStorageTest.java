package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.startmywedding.common.exception.ResourceNotFoundException;

// Local private storage, only inside a temp folder
class LocalPrivateDocumentStorageTest {

    private static final byte[] PDF = "%PDF-1.7 fake proof document".getBytes(StandardCharsets.US_ASCII);
    private static final String PDF_TYPE = "application/pdf";
    private static final String UUID_PATTERN = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";
    private static final String UNKNOWN_KEY = "3f2a1b4c-0000-4000-8000-000000000000";

    @TempDir
    Path tempDir;

    private Path rootDir;
    private LocalPrivateDocumentStorage storage;

    @BeforeEach
    void setUp() {
        rootDir = tempDir.resolve("private-documents");
        storage = new LocalPrivateDocumentStorage(rootDir);
    }

    @Test
    void saveThenLoadGivesSameBytesTypeSizeAndName() throws IOException {
        String key = storage.save(new ByteArrayInputStream(PDF), PDF_TYPE, "business-registration.pdf");

        StoredDocument document = storage.load(key);

        assertThat(document.content().getContentAsByteArray()).isEqualTo(PDF);
        assertThat(document.contentType()).isEqualTo(PDF_TYPE);
        assertThat(document.size()).isEqualTo(PDF.length);
        assertThat(document.originalFileName()).isEqualTo("business-registration.pdf");
    }

    @Test
    void saveBytesWorksToo() throws IOException {
        String key = storage.save(PDF, PDF_TYPE, null);

        StoredDocument document = storage.load(key);

        assertThat(document.content().getContentAsByteArray()).isEqualTo(PDF);
        assertThat(document.originalFileName()).isNull();
    }

    @Test
    void streamFromLoadCanBeReadAndClosed() throws IOException {
        String key = storage.save(PDF, PDF_TYPE, "proof.pdf");

        try (InputStream in = storage.load(key).content().getInputStream()) {
            assertThat(in.readAllBytes()).isEqualTo(PDF);
        }
    }

    @Test
    void folderIsOnlyCreatedOnFirstSave() {
        assertThat(rootDir).doesNotExist();

        storage.save(PDF, PDF_TYPE, "proof.pdf");

        assertThat(rootDir).isDirectory();
    }

    @Test
    void keyIsABareUuidWithoutTheFileName() throws IOException {
        String key = storage.save(PDF, PDF_TYPE, "Kasun Perera NIC 199912345678 contract.pdf");

        assertThat(key).matches(UUID_PATTERN).hasSizeLessThanOrEqualTo(255);
        assertThat(key).doesNotContainIgnoringCase("contract").doesNotContain("Kasun").doesNotContain(".pdf");
        assertThat(fileNamesInRoot()).containsExactlyInAnyOrder(key, key + ".meta");
    }

    @Test
    void twoSavesGiveDifferentKeys() {
        String first = storage.save(PDF, PDF_TYPE, "same.pdf");
        String second = storage.save(PDF, PDF_TYPE, "same.pdf");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void traversalInTheOriginalNameIsOnlyKeptAsInformation() throws IOException {
        String name = "../../etc/passwd";

        String key = storage.save(PDF, PDF_TYPE, name);

        assertThat(fileNamesInRoot()).containsExactlyInAnyOrder(key, key + ".meta");
        assertThat(tempDir.resolve("etc")).doesNotExist();
        assertThat(storage.load(key).originalFileName()).isEqualTo(name);
    }

    @Test
    void nonAsciiNameSurvives() {
        String name = "\u0DC0\u0DD2\u0DC0\u0DCF\u0DC4 proof \u2013 2026.pdf";

        String key = storage.save(PDF, PDF_TYPE, name);

        assertThat(storage.load(key).originalFileName()).isEqualTo(name);
    }

    @Test
    void blankContentTypeIsStoredAsOctetStream() {
        String key = storage.save(PDF, " ", "proof.pdf");

        assertThat(storage.load(key).contentType()).isEqualTo("application/octet-stream");
    }

    @Test
    void unknownKeyIsNotFound() {
        assertThatThrownBy(() -> storage.load(UNKNOWN_KEY))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Document not found");
    }

    @Test
    void missingMetaFileGivesOctetStreamAndNoName() throws IOException {
        String key = storage.save(PDF, PDF_TYPE, "proof.pdf");
        Files.delete(rootDir.resolve(key + ".meta"));

        StoredDocument document = storage.load(key);

        assertThat(document.content().getContentAsByteArray()).isEqualTo(PDF);
        assertThat(document.contentType()).isEqualTo("application/octet-stream");
        assertThat(document.originalFileName()).isNull();
    }

    @Test
    void onlyMetaLeftIsNotFound() throws IOException {
        String key = storage.save(PDF, PDF_TYPE, "proof.pdf");
        Files.delete(rootDir.resolve(key));

        assertThatThrownBy(() -> storage.load(key)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteRemovesBothFilesAndTwiceIsFine() throws IOException {
        String key = storage.save(PDF, PDF_TYPE, "proof.pdf");

        storage.delete(key);
        storage.delete(key);

        assertThat(fileNamesInRoot()).isEmpty();
        assertThatThrownBy(() -> storage.load(key)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteIsFineWhenEitherFileIsMissing() throws IOException {
        String noMeta = storage.save(PDF, PDF_TYPE, "a.pdf");
        String onlyMeta = storage.save(PDF, PDF_TYPE, "b.pdf");
        Files.delete(rootDir.resolve(noMeta + ".meta"));
        Files.delete(rootDir.resolve(onlyMeta));

        storage.delete(noMeta);
        storage.delete(onlyMeta);

        assertThat(fileNamesInRoot()).isEmpty();
    }

    @Test
    void deleteBeforeAnySaveIsFine() {
        storage.delete(UNKNOWN_KEY);

        assertThat(rootDir).doesNotExist();
    }

    @Test
    void deleteOnlyRemovesItsOwnDocument() throws IOException {
        String gone = storage.save(PDF, PDF_TYPE, "a.pdf");
        String kept = storage.save(PDF, PDF_TYPE, "b.pdf");

        storage.delete(gone);

        assertThat(storage.load(kept).content().getContentAsByteArray()).isEqualTo(PDF);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "../x",
            "..\\x",
            "../" + UNKNOWN_KEY,
            UNKNOWN_KEY + "/../x",
            "/etc/passwd",
            "C:\\Windows\\win.ini",
            "",
            " ",
            UNKNOWN_KEY + ".meta",
            "3F2A1B4C-0000-4000-8000-000000000000",
            " " + UNKNOWN_KEY,
            "folder/" + UNKNOWN_KEY })
    void badKeysAreRejected(String key) {
        assertThatThrownBy(() -> storage.load(key)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete(key)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nullKeyIsRejected() {
        assertThatThrownBy(() -> storage.load(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void metaFileOfARealDocumentCannotBeLoadedAsAKey() {
        String key = storage.save(PDF, PDF_TYPE, "proof.pdf");

        assertThatThrownBy(() -> storage.load(key + ".meta")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nullContentIsRejected() {
        assertThatThrownBy(() -> storage.save((InputStream) null, PDF_TYPE, "proof.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.save((byte[]) null, PDF_TYPE, "proof.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failedSaveLeavesNoFilesBehind() throws IOException {
        InputStream broken = new InputStream() {
            private int count;

            @Override
            public int read() throws IOException {
                if (count++ > 10) {
                    throw new IOException("Connection reset");
                }
                return 'x';
            }
        };

        assertThatThrownBy(() -> storage.save(broken, PDF_TYPE, "proof.pdf"))
                .isInstanceOf(UncheckedIOException.class);
        assertThat(fileNamesInRoot()).isEmpty();
    }

    @Test
    void folderThatCannotBeCreatedGivesAClearError() throws IOException {
        // A file where the folder should be
        Path blocker = Files.write(tempDir.resolve("blocker"), PDF);
        LocalPrivateDocumentStorage blocked = new LocalPrivateDocumentStorage(blocker.resolve("docs"));

        assertThatThrownBy(() -> blocked.save(PDF, PDF_TYPE, "proof.pdf"))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessageContaining("Could not create the private documents folder")
                .hasMessageContaining("app.private-documents.root-dir");
    }

    private List<String> fileNamesInRoot() throws IOException {
        if (!Files.exists(rootDir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(rootDir)) {
            return files.map(path -> path.getFileName().toString()).toList();
        }
    }
}
