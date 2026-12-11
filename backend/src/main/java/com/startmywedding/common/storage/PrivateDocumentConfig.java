package com.startmywedding.common.storage;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

// Private document storage. Only reads config here; the folder is made on the first save
@Configuration
public class PrivateDocumentConfig {

    @Bean
    public PrivateDocumentStorage privateDocumentStorage(
            @Value("${app.private-documents.root-dir:}") String rootDir,
            @Value("${app.storage.local.root-dir:}") String publicRootDir) {
        if (!StringUtils.hasText(rootDir)) {
            throw new IllegalStateException(
                    "app.private-documents.root-dir is not set (PRIVATE_DOCUMENTS_DIR in .env).");
        }
        Path privateRoot = Path.of(rootDir.trim()).toAbsolutePath().normalize();
        // The public uploads folder is served in dev, so the two must never overlap
        if (StringUtils.hasText(publicRootDir)) {
            Path publicRoot = Path.of(publicRootDir.trim()).toAbsolutePath().normalize();
            if (privateRoot.startsWith(publicRoot) || publicRoot.startsWith(privateRoot)) {
                throw new IllegalStateException("app.private-documents.root-dir must not be inside, or contain, "
                        + "the public uploads folder (app.storage.local.root-dir).");
            }
        }
        return new LocalPrivateDocumentStorage(privateRoot);
    }
}
