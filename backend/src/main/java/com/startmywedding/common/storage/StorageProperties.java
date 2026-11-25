package com.startmywedding.common.storage;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

// app.storage.* settings
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String type,
        DataSize maxFileSize,
        List<AllowedFileType> allowedTypes,
        Local local,
        S3 s3) {

    public static final String LOCAL = "local";
    public static final String S3_TYPE = "s3";

    public StorageProperties {
        // Catch typos at startup
        if (!LOCAL.equals(type) && !S3_TYPE.equals(type)) {
            throw new IllegalArgumentException("app.storage.type must be 'local' or 's3' (STORAGE_TYPE in .env)");
        }
        if (allowedTypes == null || allowedTypes.isEmpty()) {
            throw new IllegalArgumentException("app.storage.allowed-types must list at least one type");
        }
        allowedTypes = List.copyOf(allowedTypes);
    }

    public record Local(String rootDir, String baseUrl) {
    }

    public record S3(String bucket, String region, String accessKeyId, String secretAccessKey, Duration urlExpiry) {

        // Hide the keys
        @Override
        public String toString() {
            return "S3[bucket=" + bucket + ", region=" + region + ", urlExpiry=" + urlExpiry + ", keys=****]";
        }
    }
}
