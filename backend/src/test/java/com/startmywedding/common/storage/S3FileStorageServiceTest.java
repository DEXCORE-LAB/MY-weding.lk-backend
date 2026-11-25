package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.startmywedding.common.exception.BadRequestException;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

// Mocked S3, no real AWS calls
class S3FileStorageServiceTest {

    private static final String BUCKET = "test-bucket";
    private static final String KEY = "gallery/3f2a1b4c-0000-4000-8000-000000000000.webp";

    private S3Client s3Client;
    private S3Presigner presigner;
    private S3FileStorageService storage;

    @BeforeEach
    void setUp() {
        s3Client = mock(S3Client.class);
        presigner = mock(S3Presigner.class);
        storage = new S3FileStorageService(s3Client, presigner, BUCKET, Duration.ofMinutes(60), TestFiles.validator());
    }

    @Test
    void uploadPutsTheFileWithTheDetectedContentType() throws Exception {
        String key = storage.upload(TestFiles.file("cake.jpg", "image/jpeg", TestFiles.WEBP), "gallery");

        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        verify(s3Client).putObject(request.capture(), body.capture());

        assertThat(key).matches("gallery" + TestFiles.KEY_PATTERN_END + "\\.webp");
        assertThat(request.getValue().bucket()).isEqualTo(BUCKET);
        assertThat(request.getValue().key()).isEqualTo(key);
        assertThat(request.getValue().contentType()).isEqualTo("image/webp");
        try (InputStream in = body.getValue().contentStreamProvider().newStream()) {
            assertThat(in.readAllBytes()).isEqualTo(TestFiles.WEBP);
        }
    }

    @Test
    void invalidFileNeverReachesS3() {
        assertThatThrownBy(() -> storage.upload(TestFiles.file("a.jpg", "image/jpeg", TestFiles.TEXT), "gallery"))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(s3Client);
    }

    @Test
    void deleteRemovesTheObject() {
        storage.delete(KEY);

        ArgumentCaptor<DeleteObjectRequest> request = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(request.capture());
        assertThat(request.getValue().bucket()).isEqualTo(BUCKET);
        assertThat(request.getValue().key()).isEqualTo(KEY);
    }

    @Test
    void getUrlReturnsAPresignedUrlWithTheConfiguredExpiry() throws Exception {
        PresignedGetObjectRequest presigned = mock(PresignedGetObjectRequest.class);
        when(presigned.url()).thenReturn(URI.create("https://test-bucket.s3.amazonaws.com/" + KEY + "?X-Amz-Signature=abc").toURL());
        when(presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(presigned);

        String url = storage.getUrl(KEY);

        ArgumentCaptor<GetObjectPresignRequest> request = ArgumentCaptor.forClass(GetObjectPresignRequest.class);
        verify(presigner).presignGetObject(request.capture());
        assertThat(request.getValue().signatureDuration()).isEqualTo(Duration.ofMinutes(60));
        assertThat(request.getValue().getObjectRequest().bucket()).isEqualTo(BUCKET);
        assertThat(request.getValue().getObjectRequest().key()).isEqualTo(KEY);
        assertThat(url).isEqualTo("https://test-bucket.s3.amazonaws.com/" + KEY + "?X-Amz-Signature=abc");
    }

    @Test
    void badKeyNeverReachesS3() {
        assertThatThrownBy(() -> storage.getUrl("../secret.txt")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete("gallery/../x.jpg")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(s3Client, presigner);
    }
}
