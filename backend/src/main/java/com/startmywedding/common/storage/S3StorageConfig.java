package com.startmywedding.common.storage;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

// S3 beans. Keys are passed in because the SDK can't see .env
@Configuration
@ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = StorageProperties.S3_TYPE)
public class S3StorageConfig {

    private final StorageProperties.S3 s3;

    public S3StorageConfig(StorageProperties properties) {
        this.s3 = properties.s3();
        checkConfigured(s3);
    }

    @Bean(destroyMethod = "close")
    public S3Client s3Client() {
        return S3Client.builder()
                .region(Region.of(s3.region()))
                .credentialsProvider(credentials())
                .build();
    }

    @Bean(destroyMethod = "close")
    public S3Presigner s3Presigner() {
        return S3Presigner.builder()
                .region(Region.of(s3.region()))
                .credentialsProvider(credentials())
                .build();
    }

    @Bean
    public FileStorageService s3FileStorageService(S3Client s3Client, S3Presigner s3Presigner,
            FileValidator validator) {
        return new S3FileStorageService(s3Client, s3Presigner, s3.bucket(), s3.urlExpiry(), validator);
    }

    private StaticCredentialsProvider credentials() {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create(s3.accessKeyId(), s3.secretAccessKey()));
    }

    // Names only, never the values
    static void checkConfigured(StorageProperties.S3 s3) {
        List<String> missing = new ArrayList<>();
        if (isBlank(s3.bucket())) {
            missing.add("AWS_S3_BUCKET");
        }
        if (isBlank(s3.region())) {
            missing.add("AWS_REGION");
        }
        if (isBlank(s3.accessKeyId())) {
            missing.add("AWS_ACCESS_KEY_ID");
        }
        if (isBlank(s3.secretAccessKey())) {
            missing.add("AWS_SECRET_ACCESS_KEY");
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "S3 storage is not configured. Add " + String.join(", ", missing) + " to your .env file.");
        }
        if (s3.urlExpiry() == null || s3.urlExpiry().isNegative() || s3.urlExpiry().isZero()) {
            throw new IllegalStateException("app.storage.s3.url-expiry must be a positive duration, e.g. 60m");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
