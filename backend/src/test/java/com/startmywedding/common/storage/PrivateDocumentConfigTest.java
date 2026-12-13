package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

// Only the private document config, no web or DB
@ExtendWith(OutputCaptureExtension.class)
class PrivateDocumentConfigTest {

    @TempDir
    Path tempDir;

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(UserConfigurations.of(PrivateDocumentConfig.class));

    @Test
    void createsTheStorageWithoutCreatingTheFolder() {
        Path privateDir = tempDir.resolve("private-documents");

        runner.withPropertyValues(
                "app.private-documents.root-dir=" + privateDir,
                "app.storage.local.root-dir=" + tempDir.resolve("uploads"))
                .run(context -> {
                    assertThat(context).hasSingleBean(PrivateDocumentStorage.class);
                    assertThat(context.getBean(PrivateDocumentStorage.class))
                            .isInstanceOf(LocalPrivateDocumentStorage.class);
                    assertThat(privateDir).doesNotExist();
                });
    }

    @Test
    void logsTheFullFolderPathOnce(CapturedOutput output) {
        // A relative folder, like the default
        Path fullPath = Path.of("private-documents").toAbsolutePath();

        runner.withPropertyValues("app.private-documents.root-dir=private-documents")
                .run(context -> assertThat(context).hasNotFailed());

        assertThat(output).containsOnlyOnce("Private documents folder: " + fullPath);
    }

    @Test
    void blankFolderFailsAtStartup() {
        runner.withPropertyValues("app.private-documents.root-dir= ").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .hasMessageContaining("app.private-documents.root-dir is not set");
        });
    }

    @Test
    void missingFolderPropertyFailsAtStartup() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .hasMessageContaining("app.private-documents.root-dir is not set");
        });
    }

    @Test
    void sameFolderAsPublicUploadsFails() {
        Path uploads = tempDir.resolve("uploads");

        assertOverlapFails(uploads, uploads);
    }

    @Test
    void folderInsidePublicUploadsFails() {
        Path uploads = tempDir.resolve("uploads");

        assertOverlapFails(uploads.resolve("private"), uploads);
    }

    @Test
    void folderContainingPublicUploadsFails() {
        assertOverlapFails(tempDir, tempDir.resolve("uploads"));
    }

    @Test
    void dotDotTrickIntoUploadsFails() {
        Path uploads = tempDir.resolve("uploads");

        assertOverlapFails(tempDir.resolve("other").resolve("..").resolve("uploads").resolve("private"), uploads);
    }

    @Test
    void similarNameNextToUploadsIsFine() {
        runner.withPropertyValues(
                "app.private-documents.root-dir=" + tempDir.resolve("uploads-private"),
                "app.storage.local.root-dir=" + tempDir.resolve("uploads"))
                .run(context -> assertThat(context).hasSingleBean(PrivateDocumentStorage.class));
    }

    private void assertOverlapFails(Path privateDir, Path uploads) {
        runner.withPropertyValues(
                "app.private-documents.root-dir=" + privateDir,
                "app.storage.local.root-dir=" + uploads)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .hasMessageContaining("must not be inside, or contain, the public uploads folder");
                });
    }
}
