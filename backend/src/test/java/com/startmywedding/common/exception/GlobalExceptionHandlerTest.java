package com.startmywedding.common.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import com.startmywedding.common.controller.HealthController;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Checks the error JSON with a test-only controller. No database needed.
 * GlobalExceptionHandler is picked up by @WebMvcTest automatically.
 */
// Only the health controller, so new controllers in other modules don't break this test
@WebMvcTest(HealthController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class,
        GlobalExceptionHandlerTest.TestController.class })
@TestPropertySource(properties = "jwt.secret=" + GlobalExceptionHandlerTest.TEST_SECRET)
class GlobalExceptionHandlerTest {

    // Test-only key (Base64, 55 bytes). Never use it outside tests.
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1mb3ItZXhjZXB0aW9uLWhhbmRsZXItdGVzdHMtMDEyMzQ1Njc4OQ==";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void resourceNotFoundReturns404WithoutFieldErrors() throws Exception {
        mockMvc.perform(get("/api/v1/test/not-found").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Vendor not found"))
                .andExpect(jsonPath("$.path").value("/api/v1/test/not-found"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void unknownPublicUrlReturnsOur404() throws Exception {
        mockMvc.perform(get("/api/v1/vendors/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andExpect(jsonPath("$.path").value("/api/v1/vendors/does-not-exist"))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void tooManyRequestsReturns429WithRetryAfter() throws Exception {
        mockMvc.perform(get("/api/v1/test/too-many").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.message").value("Please wait 42 seconds"))
                .andExpect(jsonPath("$.path").value("/api/v1/test/too-many"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void tooManyRequestsWithACodeKeepsRetryAfter() throws Exception {
        mockMvc.perform(get("/api/v1/test/too-many-code").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.code").value("RESEND_COOLDOWN"));
    }

    @Test
    void duplicateWithACodeSendsTheCode() throws Exception {
        mockMvc.perform(get("/api/v1/test/duplicate-code").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Your application is already under review."))
                .andExpect(jsonPath("$.code").value("VENDOR_APPLICATION_UNDER_REVIEW"));
    }

    @Test
    void badRequestWithACodeSendsTheCode() throws Exception {
        mockMvc.perform(get("/api/v1/test/bad-request-code").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid or expired code"))
                .andExpect(jsonPath("$.code").value("VERIFICATION_CODE_INVALID"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void duplicateReturns409WithoutFieldErrors() throws Exception {
        mockMvc.perform(get("/api/v1/test/duplicate").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Email already in use"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void dataIntegrityViolationReturns409WithoutSqlDetails() throws Exception {
        mockMvc.perform(get("/api/v1/test/data-integrity").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The request conflicts with existing data"))
                .andExpect(content().string(not(containsString("uk_users_email"))));
    }

    @Test
    void forbiddenWithACodeSendsTheCode() throws Exception {
        mockMvc.perform(get("/api/v1/test/forbidden-code").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Your application is under review."))
                .andExpect(jsonPath("$.code").value("VENDOR_PENDING_REVIEW"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void forbiddenWithoutACodeLeavesTheKeyOut() throws Exception {
        mockMvc.perform(get("/api/v1/test/forbidden").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is disabled"))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void otherErrorsHaveNoCode() throws Exception {
        mockMvc.perform(get("/api/v1/test/duplicate").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void badRequestExceptionReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/test/bad-request").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Wedding date must be in the future"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void invalidBodyReturns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/test/validate").header(HttpHeaders.AUTHORIZATION, coupleToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("name")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("email")))
                .andExpect(jsonPath("$.fieldErrors[0].message").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors[1].message").isNotEmpty());
    }

    @Test
    void invalidRequestParamReturns400WithFieldErrors() throws Exception {
        mockMvc.perform(get("/api/v1/test/param").param("page", "-1").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));
    }

    @Test
    void wrongParamTypeReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/test/param").param("page", "abc").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'page'"));
    }

    @Test
    void missingParamReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/test/param").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required parameter 'page'"));
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/test/validate").header(HttpHeaders.AUTHORIZATION, coupleToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{bad json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @Test
    void wrongMethodReturns405WithAllowHeader() throws Exception {
        mockMvc.perform(delete("/api/v1/test/validate").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error").value("Method Not Allowed"));
    }

    @Test
    void wrongContentTypeReturns415() throws Exception {
        mockMvc.perform(post("/api/v1/test/validate").header(HttpHeaders.AUTHORIZATION, coupleToken())
                .contentType(MediaType.TEXT_PLAIN)
                .content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void unexpectedErrorReturns500WithoutItsMessage() throws Exception {
        mockMvc.perform(get("/api/v1/test/boom").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Something went wrong"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist())
                .andExpect(content().string(not(containsString("secret-db-password"))));
    }

    // Upload over the size limit → 413.
    @Test
    void uploadTooLargeReturns413() throws Exception {
        mockMvc.perform(get("/api/v1/test/too-large").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value("Content Too Large"))
                .andExpect(jsonPath("$.message").value("File is too large"))
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    // Our own size check (SMW-91) → same 413, its message stays hidden
    @Test
    void fileTooLargeExceptionReturns413() throws Exception {
        mockMvc.perform(get("/api/v1/test/file-too-large").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value("Content Too Large"))
                .andExpect(jsonPath("$.message").value("File is too large"))
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    // UnauthorizedException with a code (SMW-96) → 401 with the code
    @Test
    void unauthorizedWithCodeShowsTheCode() throws Exception {
        mockMvc.perform(get("/api/v1/test/unauthorized-code").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired application token"))
                .andExpect(jsonPath("$.code").value("APPLICATION_TOKEN_INVALID"));
    }

    // Old constructor → no code key at all
    @Test
    void unauthorizedWithoutCodeLeavesTheKeyOut() throws Exception {
        mockMvc.perform(get("/api/v1/test/unauthorized").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    // Broken upload → 400.
    @Test
    void brokenMultipartReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/test/bad-multipart").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid file upload"))
                .andExpect(content().string(not(containsString("stream ended"))));
    }

    // 401 from the filter (SecurityErrorHandler): same five keys and message as before SMW-64.
    @Test
    void securityFilter401JsonIsUnchanged() throws Exception {
        mockMvc.perform(get("/api/v1/test/not-found"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"))
                .andExpect(jsonPath("$.path").value("/api/v1/test/not-found"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    // 403 from the filter (SecurityErrorHandler): same five keys and message as before SMW-64.
    @Test
    void securityFilter403JsonIsUnchanged() throws Exception {
        mockMvc.perform(get("/api/v1/admin/anything").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("You do not have permission to access this resource"))
                .andExpect(jsonPath("$.path").value("/api/v1/admin/anything"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    // AccessDeniedException thrown inside a controller (like @PreAuthorize) gives the same 403 JSON.
    @Test
    void accessDeniedInControllerReturnsSame403Json() throws Exception {
        mockMvc.perform(get("/api/v1/test/denied").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("You do not have permission to access this resource"));
    }

    // Not logged in on a public path → 401, like Spring Security does.
    @Test
    void accessDeniedInControllerWithoutLoginReturns401Json() throws Exception {
        mockMvc.perform(get("/api/v1/vendors/denied"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"));
    }

    @Test
    void pageResponseHasTheAgreedFields() throws Exception {
        mockMvc.perform(get("/api/v1/test/page").header(HttpHeaders.AUTHORIZATION, coupleToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0]").value("Kandy Photography"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.last").value(false));
    }

    private String coupleToken() {
        return "Bearer " + jwtService.generateAccessToken(1L, "couple@example.com", Role.COUPLE);
    }

    record TestRequest(@NotBlank String name, @Email String email) {
    }

    @RestController
    static class TestController {

        @GetMapping("/api/v1/test/not-found")
        String notFound() {
            throw new ResourceNotFoundException("Vendor not found");
        }

        @GetMapping("/api/v1/test/too-many")
        String tooMany() {
            throw new TooManyRequestsException("Please wait 42 seconds", 42);
        }

        @GetMapping("/api/v1/test/too-many-code")
        String tooManyWithCode() {
            throw new TooManyRequestsException("Please wait 42 seconds", 42, "RESEND_COOLDOWN");
        }

        @GetMapping("/api/v1/test/duplicate-code")
        String duplicateWithCode() {
            throw new DuplicateResourceException("Your application is already under review.",
                    "VENDOR_APPLICATION_UNDER_REVIEW");
        }

        @GetMapping("/api/v1/test/bad-request-code")
        String badRequestWithCode() {
            throw new BadRequestException("Invalid or expired code", "VERIFICATION_CODE_INVALID");
        }

        @GetMapping("/api/v1/test/duplicate")
        String duplicate() {
            throw new DuplicateResourceException("Email already in use");
        }

        @GetMapping("/api/v1/test/data-integrity")
        String dataIntegrity() {
            throw new DataIntegrityViolationException("Duplicate entry for key 'uk_users_email'");
        }

        @GetMapping("/api/v1/test/forbidden-code")
        String forbiddenWithCode() {
            throw new ForbiddenException("Your application is under review.", "VENDOR_PENDING_REVIEW");
        }

        @GetMapping("/api/v1/test/unauthorized-code")
        String unauthorizedWithCode() {
            throw new UnauthorizedException("Invalid or expired application token", "APPLICATION_TOKEN_INVALID");
        }

        @GetMapping("/api/v1/test/unauthorized")
        String unauthorized() {
            throw new UnauthorizedException("Invalid email or password");
        }

        @GetMapping("/api/v1/test/forbidden")
        String forbidden() {
            throw new ForbiddenException("Account is disabled");
        }

        @GetMapping("/api/v1/test/bad-request")
        String badRequest() {
            throw new BadRequestException("Wedding date must be in the future");
        }

        @PostMapping("/api/v1/test/validate")
        String validate(@Valid @RequestBody TestRequest request) {
            return "ok";
        }

        @GetMapping("/api/v1/test/param")
        String param(@RequestParam @Min(0) int page) {
            return "ok";
        }

        @GetMapping("/api/v1/test/boom")
        String boom() {
            throw new RuntimeException("secret-db-password leaked");
        }

        @GetMapping({ "/api/v1/test/denied", "/api/v1/vendors/denied" })
        String denied() {
            throw new AccessDeniedException("Denied");
        }

        @GetMapping("/api/v1/test/too-large")
        String tooLarge() {
            throw new MaxUploadSizeExceededException(5 * 1024 * 1024);
        }

        @GetMapping("/api/v1/test/file-too-large")
        String fileTooLarge() {
            throw new FileTooLargeException("Proof is over 10MB");
        }

        @GetMapping("/api/v1/test/bad-multipart")
        String badMultipart() {
            throw new MultipartException("Multipart stream ended unexpectedly");
        }

        @GetMapping("/api/v1/test/page")
        PageResponse<String> page() {
            List<String> vendors = List.of("Kandy Photography", "Galle Florists");
            return PageResponse.from(new PageImpl<>(vendors, PageRequest.of(0, 2), 5));
        }
    }
}
