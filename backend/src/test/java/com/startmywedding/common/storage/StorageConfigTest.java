package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import software.amazon.awssdk.services.s3.S3Client;

// Only the storage config, no web or DB
class StorageConfigTest {

    private static final String FAKE_SECRET = "fake-secret-value-123";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(UserConfigurations.of(StorageConfig.class, S3StorageConfig.class))
            .withPropertyValues(
                    "app.storage.max-file-size=5MB",
                    "app.storage.allowed-types=jpeg,png,webp",
                    "app.storage.local.root-dir=build-test-uploads",
                    "app.storage.local.base-url=http://localhost:8080",
                    "app.storage.s3.region=ap-south-1",
                    "app.storage.s3.url-expiry=60m");

    @Test
    void localTypeGivesLocalStorageAndNoS3Client() {
        runner.withPropertyValues("app.storage.type=local").run(context -> {
            assertThat(context).hasSingleBean(FileStorageService.class);
            assertThat(context.getBean(FileStorageService.class)).isInstanceOf(LocalFileStorageService.class);
            assertThat(context).doesNotHaveBean(S3Client.class);
        });
    }

    @Test
    void s3TypeGivesS3StorageWhenEverythingIsSet() {
        runner.withPropertyValues("app.storage.type=s3",
                "app.storage.s3.bucket=test-bucket",
                "app.storage.s3.access-key-id=test-id",
                "app.storage.s3.secret-access-key=" + FAKE_SECRET).run(context -> {
                    assertThat(context).hasSingleBean(FileStorageService.class);
                    assertThat(context.getBean(FileStorageService.class)).isInstanceOf(S3FileStorageService.class);
                });
    }

    @Test
    void s3WithMissingKeysFailsWithVariableNamesButNoValues() {
        runner.withPropertyValues("app.storage.type=s3",
                "app.storage.s3.bucket=test-bucket",
                "app.storage.s3.access-key-id=",
                "app.storage.s3.secret-access-key=" + FAKE_SECRET).run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessage("S3 storage is not configured. Add AWS_ACCESS_KEY_ID to your .env file.")
                            .message().doesNotContain(FAKE_SECRET);
                });
    }

    @Test
    void localStorageIsRefusedInProd() {
        runner.withPropertyValues("app.storage.type=local")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessageContaining("Local file storage must not be used in prod");
                });
    }

    @Test
    void unknownTypeFailsAtStartup() {
        runner.withPropertyValues("app.storage.type=S3").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .hasMessageContaining("app.storage.type must be 'local' or 's3'");
        });
    }

    @Test
    void s3SettingsNeverPrintTheKeys() {
        StorageProperties.S3 s3 = new StorageProperties.S3("b", "ap-south-1", "AKIA-test-id", FAKE_SECRET, null);

        assertThat(s3.toString()).doesNotContain(FAKE_SECRET).doesNotContain("AKIA-test-id");
    }
}
