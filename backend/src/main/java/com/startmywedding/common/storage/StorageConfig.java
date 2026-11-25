package com.startmywedding.common.storage;

import java.nio.file.Path;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

// Picks local or s3 storage from app.storage.type
@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    @Bean
    public FileValidator fileValidator(StorageProperties properties) {
        return new FileValidator(properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = StorageProperties.LOCAL)
    public FileStorageService localFileStorageService(StorageProperties properties, FileValidator validator,
            Environment environment) {
        // Local files are public, so never in prod
        if (environment.matchesProfiles("prod")) {
            throw new IllegalStateException("Local file storage must not be used in prod. Set app.storage.type=s3.");
        }
        StorageProperties.Local local = properties.local();
        return new LocalFileStorageService(Path.of(local.rootDir()), local.baseUrl(), validator);
    }
}
