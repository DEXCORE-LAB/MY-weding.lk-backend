package com.startmywedding.common.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.controller.HealthController;

/**
 * Checks the security rules with a test-only controller. No database needed.
 */
// Only the health controller, so new controllers in other modules don't break this test
@WebMvcTest(HealthController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class,
        SecurityConfigTest.TestController.class })
@TestPropertySource(properties = "jwt.secret=" + JwtServiceTest.TEST_SECRET)
class SecurityConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());
    }

    @Test
    void protectedPathWithoutTokenReturns401Json() throws Exception {
        mockMvc.perform(get("/api/v1/test/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/v1/test/me"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void invalidTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenIsAcceptedAndUserIsAvailable() throws Exception {
        mockMvc.perform(get("/api/v1/test/me").header(HttpHeaders.AUTHORIZATION, bearer(7L, Role.VENDOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.role").value("VENDOR"));
    }

    @Test
    void coupleTokenCanUseCouplePaths() throws Exception {
        mockMvc.perform(get("/api/v1/couple/test").header(HttpHeaders.AUTHORIZATION, bearer(1L, Role.COUPLE)))
                .andExpect(status().isOk());
    }

    @Test
    void coupleTokenOnAdminPathReturns403Json() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").header(HttpHeaders.AUTHORIZATION, bearer(1L, Role.COUPLE)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    void adminTokenCanUseAdminPaths() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").header(HttpHeaders.AUTHORIZATION, bearer(1L, Role.ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void vendorTokenOnCouplePathReturns403() throws Exception {
        mockMvc.perform(get("/api/v1/couple/test").header(HttpHeaders.AUTHORIZATION, bearer(1L, Role.VENDOR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void publicVendorListingIsOpenForGetOnly() throws Exception {
        mockMvc.perform(get("/api/v1/vendors/test"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/vendors/test"))
                .andExpect(status().isUnauthorized());
    }

    private String bearer(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
    }

    @RestController
    static class TestController {

        @GetMapping("/api/v1/test/me")
        Map<String, Object> me(@AuthenticationPrincipal AuthenticatedUser user) {
            return Map.of("id", user.id(), "role", user.role().name());
        }

        @GetMapping({ "/api/v1/couple/test", "/api/v1/admin/test", "/api/v1/vendors/test" })
        String ok() {
            return "ok";
        }

        @PostMapping("/api/v1/vendors/test")
        String create() {
            return "created";
        }
    }
}
