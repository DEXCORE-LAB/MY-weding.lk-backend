package com.startmywedding.common.storage;

import java.time.Duration;

import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.storage.FileValidator.ValidatedFile;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

// Prod storage: private S3 bucket with presigned URLs
public class S3FileStorageService implements FileStorageService {

    private final S3Client s3Client;
    private final S3Presigner presigner;
    private final String bucket;
    private final Duration urlExpiry;
    private final FileValidator validator;

    public S3FileStorageService(S3Client s3Client, S3Presigner presigner, String bucket, Duration urlExpiry,
            FileValidator validator) {
        this.s3Client = s3Client;
        this.presigner = presigner;
        this.bucket = bucket;
        this.urlExpiry = urlExpiry;
        this.validator = validator;
    }

    @Override
    public String upload(MultipartFile file, String folder) {
        ValidatedFile validated = validator.validate(file);
        String key = StorageKeys.newKey(folder, validated.type());
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                // From the real bytes
                .contentType(validated.type().mimeType())
                .build();
        s3Client.putObject(request, RequestBody.fromBytes(validated.content()));
        return key;
    }

    @Override
    public void delete(String key) {
        StorageKeys.checkKey(key);
        // Fine if it's already gone
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    @Override
    public String getUrl(String key) {
        StorageKeys.checkKey(key);
        // Signed locally, no AWS call
        GetObjectPresignRequest request = GetObjectPresignRequest.builder()
                .signatureDuration(urlExpiry)
                .getObjectRequest(get -> get.bucket(bucket).key(key))
                .build();
        return presigner.presignGetObject(request).url().toString();
    }
}
