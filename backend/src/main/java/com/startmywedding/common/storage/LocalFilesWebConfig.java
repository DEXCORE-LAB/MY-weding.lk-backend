package com.startmywedding.common.storage;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Dev only: serves uploads at /api/v1/dev-files/**
@Configuration
@ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = StorageProperties.LOCAL)
public class LocalFilesWebConfig implements WebMvcConfigurer {

    private final String location;

    public LocalFilesWebConfig(@Value("${app.storage.local.root-dir}") String rootDir) {
        // Needs a trailing slash
        String uri = Path.of(rootDir).toAbsolutePath().normalize().toUri().toString();
        this.location = uri.endsWith("/") ? uri : uri + "/";
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Spring blocks ../ here already
        registry.addResourceHandler(LocalFileStorageService.URL_PATH + "**")
                .addResourceLocations(location);
    }
}
