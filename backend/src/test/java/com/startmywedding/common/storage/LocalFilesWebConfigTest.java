package com.startmywedding.common.storage;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.startmywedding.common.controller.HealthController;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;

// Dev files: public GET from the local folder
// Only the health controller, so new controllers in other modules don't break this test
@WebMvcTest(HealthController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
class LocalFilesWebConfigTest {

    // Test-only key
    private static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1mb3ItZXhjZXB0aW9uLWhhbmRsZXItdGVzdHMtMDEyMzQ1Njc4OQ==";
    private static final String KEY = "gallery/3f2a1b4c-0000-4000-8000-000000000000.png";

    @TempDir
    static Path rootDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> TEST_SECRET);
        registry.add("app.storage.type", () -> "local");
        registry.add("app.storage.local.root-dir", () -> rootDir.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void savedFileIsServedWithoutLogin() throws Exception {
        writeFile(KEY, TestFiles.PNG);

        mockMvc.perform(get("/api/v1/dev-files/" + KEY))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(TestFiles.PNG));
    }

    @Test
    void missingFileReturnsOur404() throws Exception {
        mockMvc.perform(get("/api/v1/dev-files/gallery/3f2a1b4c-0000-4000-8000-00000000ffff.jpg"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void onlyGetIsPublic() throws Exception {
        mockMvc.perform(post("/api/v1/dev-files/" + KEY))
                .andExpect(status().isUnauthorized());
    }

    private static void writeFile(String key, byte[] content) throws IOException {
        Path file = rootDir.resolve(key);
        Files.createDirectories(file.getParent());
        Files.write(file, content);
    }
}
