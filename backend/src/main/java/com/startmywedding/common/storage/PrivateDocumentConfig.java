package com.startmywedding.common.storage;

import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

// Private document storage. Only reads config here; the folder is made on the first save
@Configuration
public class PrivateDocumentConfig {

    private static final Logger log = LoggerFactory.getLogger(PrivateDocumentConfig.class);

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
        // The default is relative, so this shows if the app runs from the wrong folder
        log.info("Private documents folder: {}", privateRoot);
        return new LocalPrivateDocumentStorage(privateRoot);
    }
}
