package com.startmywedding.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.startmywedding.common.controller.HealthController;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;

// No URL ever returns a private document, even with local dev files switched on
@WebMvcTest(HealthController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, PrivateDocumentConfig.class })
class PrivateDocumentsNotServedTest {

    // Test-only key
    private static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1mb3ItZXhjZXB0aW9uLWhhbmRsZXItdGVzdHMtMDEyMzQ1Njc4OQ==";
    private static final String MARKER = "SECRET-PROOF-MARKER";
    private static final byte[] PDF = ("%PDF-1.7 " + MARKER).getBytes(StandardCharsets.US_ASCII);

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> TEST_SECRET);
        registry.add("app.storage.type", () -> "local");
        // Side by side, so ../private-documents from the public folder would reach it
        registry.add("app.storage.local.root-dir", () -> tempDir.resolve("uploads").toString());
        registry.add("app.private-documents.root-dir", () -> tempDir.resolve("private-documents").toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PrivateDocumentStorage storage;

    @Autowired
    private JwtService jwtService;

    @Test
    void publicDevFilesStillWorkInThisSetup() throws Exception {
        String key = "gallery/3f2a1b4c-0000-4000-8000-000000000000.png";
        Path file = tempDir.resolve("uploads").resolve(key);
        Files.createDirectories(file.getParent());
        Files.write(file, TestFiles.PNG);

        mockMvc.perform(get("/api/v1/dev-files/" + key))
                .andExpect(status().isOk())
                .andExpect(content().bytes(TestFiles.PNG));
    }

    @Test
    void privateDocumentIsNeverServedWithoutAToken() throws Exception {
        String key = saveDocument();

        for (String path : guesses(key)) {
            assertNotServed(get(URI.create(path)), path);
        }
    }

    @Test
    void privateDocumentIsNeverServedEvenToAnAdmin() throws Exception {
        String key = saveDocument();
        String token = "Bearer " + jwtService.generateAccessToken(1L, "admin@example.com", Role.ADMIN);

        for (String path : guesses(key)) {
            assertNotServed(get(URI.create(path)).header(HttpHeaders.AUTHORIZATION, token), path);
        }
    }

    // Saved through the real bean, and really on disk
    private String saveDocument() throws IOException {
        String key = storage.save(PDF, "application/pdf", "proof.pdf");
        assertThat(storage.load(key).content().getContentAsByteArray()).isEqualTo(PDF);
        return key;
    }

    private static List<String> guesses(String key) {
        return List.of(
                "/" + key,
                "/" + key + ".meta",
                "/private-documents/" + key,
                "/private-documents/" + key + ".meta",
                "/api/v1/private-documents/" + key,
                "/api/v1/dev-files/" + key,
                "/api/v1/dev-files/private-documents/" + key,
                "/api/v1/dev-files/../private-documents/" + key,
                "/api/v1/dev-files/%2e%2e/private-documents/" + key,
                "/api/v1/dev-files/..%2fprivate-documents%2f" + key,
                "/static/" + key,
                "/files/" + key);
    }

    private void assertNotServed(MockHttpServletRequestBuilder request, String path) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(request).andReturn().getResponse();

        assertThat(response.getStatus()).as("status for %s", path).isNotEqualTo(200).isBetween(400, 499);
        assertThat(response.getContentAsString()).as("body for %s", path).doesNotContain(MARKER);
    }
}
