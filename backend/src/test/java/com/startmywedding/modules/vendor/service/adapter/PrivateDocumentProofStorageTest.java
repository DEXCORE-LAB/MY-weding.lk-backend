package com.startmywedding.modules.vendor.service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.storage.PrivateDocumentStorage;
import com.startmywedding.common.storage.StoredDocument;

// KL's storage mocked: what we pass in, what comes back, and that the stream always gets closed
class PrivateDocumentProofStorageTest {

    private static final String KEY = "3f2a1b4c-9d8e-4f00-8a1b-2c3d4e5f6a7b";
    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.US_ASCII);

    private final PrivateDocumentStorage documents = mock(PrivateDocumentStorage.class);
    private final MultipartFile file = mock(MultipartFile.class);
    private final PrivateDocumentProofStorage storage = new PrivateDocumentProofStorage(documents);
    private TrackedStream stream;

    @BeforeEach
    void setUp() throws IOException {
        stream = new TrackedStream(PDF);
        when(file.getInputStream()).thenReturn(stream);
        // The browser's type is ignored on purpose
        when(file.getContentType()).thenReturn("application/octet-stream");
        when(file.getOriginalFilename()).thenReturn("business-registration.pdf");
    }

    @Test
    void savesAsPdfWithTheOriginalNameAndReturnsTheKey() {
        when(documents.save(any(InputStream.class), anyString(), anyString())).thenReturn(KEY);

        assertThat(storage.storePrivate(file)).isEqualTo(KEY);
        verify(documents).save(same(stream), eq("application/pdf"), eq("business-registration.pdf"));
        assertThat(stream.closed).isTrue();
    }

    @Test
    void streamIsClosedAndTheErrorPassesThroughWhenSaveFails() {
        UncheckedIOException diskFull = new UncheckedIOException("Could not save private document",
                new IOException("disk full"));
        when(documents.save(any(InputStream.class), anyString(), anyString())).thenThrow(diskFull);

        assertThatThrownBy(() -> storage.storePrivate(file)).isSameAs(diskFull);
        assertThat(stream.closed).isTrue();
    }

    @Test
    void otherStorageErrorsPassThroughUnchanged() {
        IllegalArgumentException bug = new IllegalArgumentException("Document content is required");
        when(documents.save(any(InputStream.class), anyString(), anyString())).thenThrow(bug);

        assertThatThrownBy(() -> storage.storePrivate(file)).isSameAs(bug);
        assertThat(stream.closed).isTrue();
    }

    @Test
    void unreadableUploadIsAnUncheckedIoError() throws IOException {
        IOException cause = new IOException("temp file gone");
        when(file.getInputStream()).thenThrow(cause);

        assertThatThrownBy(() -> storage.storePrivate(file))
                .isInstanceOf(UncheckedIOException.class)
                .hasCause(cause);
        verify(documents, never()).save(any(InputStream.class), anyString(), anyString());
    }

    @Test
    void loadIsPassedOn() {
        StoredDocument document = new StoredDocument(new ByteArrayResource(PDF), "application/pdf", PDF.length,
                "business-registration.pdf");
        when(documents.load(KEY)).thenReturn(document);

        assertThat(storage.load(KEY)).isSameAs(document);
    }

    @Test
    void deleteIsPassedOn() {
        storage.delete(KEY);
        verify(documents).delete(KEY);
    }

    @Test
    void deleteErrorsPassThroughUnchanged() {
        IllegalArgumentException badKey = new IllegalArgumentException("Invalid private document key");
        doThrow(badKey).when(documents).delete("not-a-uuid");

        assertThatThrownBy(() -> storage.delete("not-a-uuid")).isSameAs(badKey);
    }

    // Remembers whether close() was called
    private static final class TrackedStream extends ByteArrayInputStream {
        private boolean closed;

        TrackedStream(byte[] bytes) {
            super(bytes);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
