package com.startmywedding.modules.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.TooManyRequestsException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.auth.config.AuthConfig;
import com.startmywedding.modules.auth.dto.request.CoupleRegisterRequest;
import com.startmywedding.modules.auth.dto.response.AccessTokenResponse;
import com.startmywedding.modules.auth.dto.response.LoginResponse;
import com.startmywedding.modules.auth.dto.response.VerifyEmailResponse;
import com.startmywedding.modules.auth.ratelimit.AuthRateLimiter;
import com.startmywedding.modules.auth.service.AuthErrorCodes;
import com.startmywedding.modules.auth.service.AuthService;
import com.startmywedding.modules.auth.service.EmailVerificationService;
import com.startmywedding.modules.auth.service.PasswordResetService;
import com.startmywedding.modules.auth.service.RefreshTokenCookies;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.entity.VendorAccountStatus;

import jakarta.servlet.http.Cookie;

/**
 * HTTP layer of /api/v1/auth with the real security rules. AuthService is mocked, no database.
 */
@WebMvcTest(AuthController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, AuthConfig.class,
        RefreshTokenCookies.class })
@TestPropertySource(properties = { "jwt.secret=" + AuthControllerTest.TEST_SECRET,
        "app.auth.email-verification-code-secret=" + AuthControllerTest.TEST_CODE_SECRET })
class AuthControllerTest {

    // Test-only key, never use it outside tests.
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";
    // Test-only key for email code hashes (EMAIL_VERIFICATION_CODE_SECRET), so tests run without .env
    static final String TEST_CODE_SECRET = "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==";

    private static final String VALID_VENDOR_BODY = """
            {"email": "vendor@example.com", "password": "Password1", "fullName": "Saman Studio", "phone": "+94771234567"}
            """;

    // SMW-94 couple body; values are raw JSON so tests can swap in null, false or a number
    private static final Map<String, String> VALID_COUPLE_FIELDS = Map.of(
            "email", "\"couple@example.com\"",
            "password", "\"Password1\"",
            "brideName", "\"Nimali\"",
            "groomName", "\"Kasun\"",
            "phone", "\"+94 77 123 4567\"",
            "acceptedTerms", "true");

    private static final String VALID_COUPLE_BODY = coupleBody(Map.of());

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    // A mock's check() does nothing, so every request is allowed; real limits: AuthRateLimitWebTest
    @MockitoBean
    private AuthRateLimiter rateLimiter;

    // ---- register ----

    @Test
    void registerCoupleReturns201WithUserInfo() throws Exception {
        when(authService.registerCouple(any())).thenReturn(couple(1L));

        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(VALID_COUPLE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("couple@example.com"))
                .andExpect(jsonPath("$.role").value("COUPLE"))
                .andExpect(jsonPath("$.fullName").value("Nimali & Kasun"))
                .andExpect(jsonPath("$.brideName").value("Nimali"))
                .andExpect(jsonPath("$.groomName").value("Kasun"))
                .andExpect(jsonPath("$.phone").value("+94771234567"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.termsAcceptedAt").doesNotExist())
                // No auto-login on register.
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        verify(authService, never()).register(any(), any());
    }

    @Test
    void registerCouplePassesTheTrimmedNamesAndTheRawPhoneToTheService() throws Exception {
        when(authService.registerCouple(any())).thenReturn(couple(1L));

        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(coupleBody(Map.of("brideName", "\"  Nimali \"", "groomName", "\" Kasun\""))))
                .andExpect(status().isCreated());

        ArgumentCaptor<CoupleRegisterRequest> request = ArgumentCaptor.forClass(CoupleRegisterRequest.class);
        verify(authService).registerCouple(request.capture());
        assertThat(request.getValue()).isEqualTo(new CoupleRegisterRequest("couple@example.com", "Password1",
                "Nimali", "Kasun", "+94 77 123 4567", true));
    }

    @Test
    void registerVendorUsesVendorRole() throws Exception {
        when(authService.register(any(), eq(Role.VENDOR))).thenReturn(user(2L, "vendor@example.com", Role.VENDOR));

        mockMvc.perform(post("/api/v1/auth/register/vendor").contentType(MediaType.APPLICATION_JSON)
                .content(VALID_VENDOR_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("VENDOR"))
                .andExpect(jsonPath("$.vendorStatus").value("EMAIL_NOT_VERIFIED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        verify(authService).register(any(), eq(Role.VENDOR));
    }

    @Test
    void coupleHasANullVendorStatus() throws Exception {
        when(authService.registerCouple(any())).thenReturn(couple(1L));

        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(VALID_COUPLE_BODY))
                .andExpect(status().isCreated())
                // The key is there, with null
                .andExpect(jsonPath("$.vendorStatus").value(nullValue()));
    }

    @Test
    void vendorRegisterUnderReviewReturns409WithItsMessage() throws Exception {
        when(authService.register(any(), eq(Role.VENDOR)))
                .thenThrow(new DuplicateResourceException(AuthService.APPLICATION_UNDER_REVIEW,
                        AuthErrorCodes.VENDOR_APPLICATION_UNDER_REVIEW));

        mockMvc.perform(post("/api/v1/auth/register/vendor").contentType(MediaType.APPLICATION_JSON)
                .content(VALID_VENDOR_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Your application is already under review."))
                .andExpect(jsonPath("$.code").value("VENDOR_APPLICATION_UNDER_REVIEW"));
    }

    @Test
    void vendorReapplyWithinTheCooldownReturns429WithRetryAfter() throws Exception {
        when(authService.register(any(), eq(Role.VENDOR)))
                .thenThrow(new TooManyRequestsException("Please wait 42 seconds before requesting a new code.", 42,
                        AuthErrorCodes.VENDOR_REAPPLY_COOLDOWN));

        mockMvc.perform(post("/api/v1/auth/register/vendor").contentType(MediaType.APPLICATION_JSON)
                .content(VALID_VENDOR_BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.code").value("VENDOR_REAPPLY_COOLDOWN"));
    }

    @Test
    void registerDuplicateEmailReturns409() throws Exception {
        when(authService.registerCouple(any())).thenThrow(new DuplicateResourceException("Email already registered"));

        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(VALID_COUPLE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Email already registered"))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void registerInvalidBodyReturns400WithOneFieldErrorPerBadField() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "not-an-email", "password": "abcdefgh", "brideName": " ", "groomName": "",
                         "phone": "12", "acceptedTerms": false}
                        """))
                .andExpect(status().isBadRequest())
                // The shape the frontend reads
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/register/couple"))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(containsInAnyOrder(
                        "email", "password", "brideName", "groomName", "phone", "acceptedTerms")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')].message")
                        .value(hasItems("must contain at least one letter and one number")));
        verifyNoInteractions(authService);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', value = {
            "brideName     | null                   | must not be blank",
            "brideName     | '\"   \"'              | must not be blank",
            "groomName     | '\"\"'                 | must not be blank",
            "groomName     | '\"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\"' | size must be between 0 and 60",
            "phone         | null                   | must not be blank",
            "phone         | '\"94771234567\"'      | must be a Sri Lankan mobile number, e.g. +94 77 123 4567",
            "phone         | '\"0112345678\"'       | must be a Sri Lankan mobile number, e.g. +94 77 123 4567",
            "acceptedTerms | false                  | must be accepted",
            "acceptedTerms | null                   | must be accepted",
            "email         | '\"not-an-email\"'     | must be a well-formed email address",
            "password      | '\"short1\"'           | size must be between 8 and 72"
    })
    void eachBadFieldGetsItsOwnFieldError(String field, String rawValue, String message) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(coupleBody(Map.of(field, rawValue))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].message").value(message));
        verifyNoInteractions(authService);
    }

    @Test
    void missingTermsKeyIsTheSameErrorAsFalse() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(coupleBody(Map.of("acceptedTerms", "omit"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("acceptedTerms"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be accepted"));
        verifyNoInteractions(authService);
    }

    @Test
    void registerPasswordOver72BytesReturns400() throws Exception {
        // 30 characters but 86 bytes (each Sinhala letter is 3 bytes), so @Size alone would pass it
        String password = "a1" + "ශ".repeat(28);
        mockMvc.perform(post("/api/v1/auth/register/couple").contentType(MediaType.APPLICATION_JSON)
                .content(coupleBody(Map.of("password", "\"" + password + "\""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')].message")
                        .value(hasItems("must be at most 72 bytes")));
        verifyNoInteractions(authService);
    }

    @Test
    void vendorRegisterStillUsesTheOldBodyWithFullName() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register/vendor").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "vendor@example.com", "password": "Password1", "fullName": "", "phone": "12"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(containsInAnyOrder("fullName", "phone")));
        verifyNoInteractions(authService);
    }

    // ---- login ----

    @Test
    void loginReturnsAccessTokenAndSetsRefreshCookie() throws Exception {
        LoginResponse body = new LoginResponse("access-token", 900,
                new LoginResponse.LoggedInUser(1L, "couple@example.com", Role.COUPLE, "Nimal Perera"));
        when(authService.login(any())).thenReturn(new AuthService.LoginResult(body, "raw-refresh-token"));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "password": "Password1"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-token"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.id").value(1))
                .andExpect(jsonPath("$.user.role").value("COUPLE"))
                .andExpect(jsonPath("$.user.fullName").value("Nimal Perera"))
                // The refresh token is only in the cookie, never in the JSON.
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=raw-refresh-token")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Lax")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/api/v1/auth")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=604800")))
                // Secure is off in dev (no HTTPS), on in prod.
                .andExpect(header().string(HttpHeaders.SET_COOKIE, not(containsString("Secure"))));
    }

    @Test
    void loginWithBadCredentialsReturns401() throws Exception {
        when(authService.login(any())).thenThrow(new UnauthorizedException(AuthService.INVALID_CREDENTIALS));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "password": "WrongPassword1"}
                        """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void loginDisabledAccountReturns403() throws Exception {
        when(authService.login(any())).thenThrow(new ForbiddenException(AuthService.ACCOUNT_DISABLED));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "password": "Password1"}
                        """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is disabled"))
                .andExpect(jsonPath("$.code").doesNotExist())
                // Never a new session; any old cookie is deleted
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=;")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void loginVendorNotApprovedReturns403WithTheCodeAndNoSession() throws Exception {
        when(authService.login(any())).thenThrow(new ForbiddenException(
                "Your application is under review. We'll email you when it's decided.", "VENDOR_PENDING_REVIEW"));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "vendor@example.com", "password": "Password1"}
                        """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("VENDOR_PENDING_REVIEW"))
                .andExpect(jsonPath("$.message").value("Your application is under review. We'll email you when it's decided."))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, not(containsString("raw-refresh-token"))));
    }

    @Test
    void refreshForRejectedVendorReturns403WithCodeAndClearsTheCookie() throws Exception {
        when(authService.refresh("old-refresh-token")).thenThrow(new ForbiddenException(
                "Your application was not approved. Check your email for the reasons, then register again to re-apply.",
                "VENDOR_REJECTED"));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", "old-refresh-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_REJECTED"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=;")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/api/v1/auth")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void loginUnverifiedCoupleReturns403EmailNotVerifiedAndClearsTheCookie() throws Exception {
        when(authService.login(any())).thenThrow(new ForbiddenException(
                AuthService.EMAIL_NOT_VERIFIED, AuthErrorCodes.EMAIL_NOT_VERIFIED));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "password": "Password1"}
                        """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"))
                .andExpect(jsonPath("$.message").value("Please verify your email before logging in."))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=;")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void refreshForUnverifiedCoupleReturns403EmailNotVerifiedAndClearsTheCookie() throws Exception {
        when(authService.refresh("old-refresh-token")).thenThrow(new ForbiddenException(
                AuthService.EMAIL_NOT_VERIFIED, AuthErrorCodes.EMAIL_NOT_VERIFIED));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", "old-refresh-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"))
                .andExpect(jsonPath("$.message").value("Please verify your email before logging in."))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=;")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/api/v1/auth")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void refreshForDisabledUserNowClearsTheCookieToo() throws Exception {
        // The gap found in SMW-90 Step 0: the 403 used to leave the cookie in the browser
        when(authService.refresh("old-refresh-token")).thenThrow(new ForbiddenException(AuthService.ACCOUNT_DISABLED));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", "old-refresh-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is disabled"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void loginWithEmptyBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("email", "password")));
    }

    // ---- refresh ----

    @Test
    void refreshReadsCookieAndRotatesIt() throws Exception {
        when(authService.refresh("old-refresh-token")).thenReturn(
                new AuthService.RefreshResult(new AccessTokenResponse("new-access-token", 900), "new-refresh-token"));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", "old-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-access-token"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=new-refresh-token")));
    }

    @Test
    void refreshWithoutCookieReturns401() throws Exception {
        when(authService.refresh(isNull()))
                .thenThrow(new UnauthorizedException("Invalid or expired refresh token"));

        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired refresh token"));
    }

    // ---- logout ----

    @Test
    void logoutRevokesTokenAndClearsCookieWithoutAccessToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("refresh_token", "old-refresh-token")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("refresh_token=")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
        verify(authService).logout("old-refresh-token");
    }

    // ---- me ----

    @Test
    void meWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        verifyNoInteractions(authService);
    }

    @Test
    void meWithTokenReturnsCurrentUser() throws Exception {
        when(authService.me(5L)).thenReturn(user(5L, "vendor@example.com", Role.VENDOR));
        String token = jwtService.generateAccessToken(5L, "vendor@example.com", Role.VENDOR);

        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.email").value("vendor@example.com"))
                .andExpect(jsonPath("$.role").value("VENDOR"));
    }

    @Test
    void onlyTheExactAuthPathsArePublic() throws Exception {
        // Public paths are POST-only, so a GET on them needs a token.
        mockMvc.perform(get("/api/v1/auth/login"))
                .andExpect(status().isUnauthorized());
    }

    // ---- forgot password ----

    @Test
    void forgotPasswordReturns204WithoutAToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "nobody@example.com"}
                        """))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        // Whether the email exists is the service's business; the answer is the same
        verify(authService).forgotPassword("nobody@example.com");
    }

    @Test
    void forgotPasswordWithInvalidEmailReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "not-an-email"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("email")));
        verifyNoInteractions(authService);
    }

    // ---- reset password ----

    @Test
    void resetPasswordReturns204WithoutAToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "raw-reset-token", "newPassword": "NewPassword2"}
                        """))
                .andExpect(status().isNoContent());
        verify(authService).resetPassword("raw-reset-token", "NewPassword2");
    }

    @Test
    void resetPasswordWithWeakPasswordReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "raw-reset-token", "newPassword": "short"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'newPassword')].message")
                        .value(hasItems("must contain at least one letter and one number")))
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("newPassword")));
        verify(authService, never()).resetPassword(anyString(), anyString());
    }

    @Test
    void resetPasswordOver72BytesReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "raw-reset-token", "newPassword": "%s"}
                        """.formatted("a1" + "ශ".repeat(28))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'newPassword')].message")
                        .value(hasItems("must be at most 72 bytes")));
        verifyNoInteractions(authService);
    }

    @Test
    void resetPasswordWithoutTokenReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"newPassword": "NewPassword2"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("token")));
        verifyNoInteractions(authService);
    }

    @Test
    void resetPasswordWithInvalidLinkReturns400WithMessage() throws Exception {
        doThrow(new BadRequestException(PasswordResetService.INVALID_RESET_LINK))
                .when(authService).resetPassword("used-token", "NewPassword2");

        mockMvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "used-token", "newPassword": "NewPassword2"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This reset link is invalid or has expired"));
    }

    @Test
    void passwordResetPathsArePostOnly() throws Exception {
        mockMvc.perform(get("/api/v1/auth/forgot-password")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/reset-password")).andExpect(status().isUnauthorized());
    }

    // ---- verify email (SMW-89: email + 6-digit code) ----

    @Test
    void verifyEmailReturns204WithoutALogin() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "code": "042913"}
                        """))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        // Leading zero kept: the code is a string
        verify(authService).verifyEmail("couple@example.com", "042913");
    }

    @Test
    void verifyEmailForAVendorReturns200WithTheApplicationToken() throws Exception {
        when(authService.verifyEmail("vendor@example.com", "042913"))
                .thenReturn(Optional.of(new VerifyEmailResponse("raw-application-token", 3600)));

        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "vendor@example.com", "code": "042913"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationToken").value("raw-application-token"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                // Not a login: no access token, no cookie
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void verifyEmailWithEmptyBodyReturns400ForBothFields() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("email", "code")));
        verifyNoInteractions(authService);
    }

    @Test
    void verifyEmailCodeMustBeExactlySixAsciiDigits() throws Exception {
        // Too short, too long, a letter, spaces, Arabic-Indic digits (not 0-9)
        for (String code : new String[] { "12345", "1234567", "12a456", " 123456", "", "\u0661\u0662\u0663\u0664\u0665\u0666" }) {
            mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\": \"couple@example.com\", \"code\": \"" + code + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("code"))
                    .andExpect(jsonPath("$.fieldErrors[0].message").value("must be exactly 6 digits"));
        }
        verifyNoInteractions(authService);
    }

    @Test
    void verifyEmailWithBadEmailReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "not-an-email", "code": "042913"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("email")));
        verifyNoInteractions(authService);
    }

    @Test
    void verifyEmailWithWrongCodeReturns400WithMessage() throws Exception {
        doThrow(new BadRequestException(EmailVerificationService.INVALID_CODE,
                AuthErrorCodes.VERIFICATION_CODE_INVALID))
                .when(authService).verifyEmail("couple@example.com", "111111");

        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "code": "111111"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid or expired code"))
                .andExpect(jsonPath("$.code").value("VERIFICATION_CODE_INVALID"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void verifyEmailWhenLockedReturns400TooManyAttempts() throws Exception {
        doThrow(new BadRequestException(EmailVerificationService.TOO_MANY_ATTEMPTS,
                AuthErrorCodes.VERIFICATION_CODE_LOCKED))
                .when(authService).verifyEmail("couple@example.com", "111111");

        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com", "code": "111111"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Too many attempts. Request a new code."))
                .andExpect(jsonPath("$.code").value("VERIFICATION_CODE_LOCKED"));
    }

    @Test
    void oldTokenBodyIsRejected() throws Exception {
        // What the frontend still sends until SMW-93
        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "raw-verify-token"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("email", "code")));
        verifyNoInteractions(authService);
    }

    @Test
    void verifyEmailIsPostOnly() throws Exception {
        mockMvc.perform(get("/api/v1/auth/verify-email")).andExpect(status().isUnauthorized());
    }

    // ---- resend verification (SMW-89: public, by email) ----

    @Test
    void resendVerificationIsPublicAndUsesTheEmail() throws Exception {
        mockMvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com"}
                        """))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(authService).resendVerification("couple@example.com");
    }

    @Test
    void resendVerificationNeedsAValidEmail() throws Exception {
        mockMvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("email")));
        mockMvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "not-an-email"}
                        """))
                .andExpect(status().isBadRequest());
        // No body at all (the old logged-in call)
        mockMvc.perform(post("/api/v1/auth/resend-verification"))
                .andExpect(status().is4xxClientError());
        verifyNoInteractions(authService);
    }

    @Test
    void resendWithinTheCooldownReturns429WithRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException("Please wait 42 seconds before requesting a new code.", 42,
                AuthErrorCodes.RESEND_COOLDOWN))
                .when(authService).resendVerification("couple@example.com");

        mockMvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "couple@example.com"}
                        """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.message").value("Please wait 42 seconds before requesting a new code."))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/resend-verification"))
                .andExpect(jsonPath("$.code").value("RESEND_COOLDOWN"));
    }

    @Test
    void frontendOnAnotherOriginCanReadRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException("Please wait 42 seconds before requesting a new code.", 42,
                AuthErrorCodes.RESEND_COOLDOWN))
                .when(authService).resendVerification("couple@example.com");

        mockMvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .content("""
                        {"email": "couple@example.com"}
                        """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                // Without this the browser hides Retry-After from the frontend's JavaScript
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("Retry-After")));
    }

    @Test
    void meShowsEmailVerifiedForTheFrontendBanner() throws Exception {
        when(authService.me(5L)).thenReturn(user(5L, "couple@example.com", Role.COUPLE));
        String token = jwtService.generateAccessToken(5L, "couple@example.com", Role.COUPLE);

        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(false));
    }

    // The valid couple body with some fields replaced; "omit" leaves the key out
    private static String coupleBody(Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String key : new String[] { "email", "password", "brideName", "groomName", "phone", "acceptedTerms" }) {
            fields.put(key, overrides.getOrDefault(key, VALID_COUPLE_FIELDS.get(key)));
        }
        return fields.entrySet().stream()
                .filter(e -> !"omit".equals(e.getValue()))
                .map(e -> "\"" + e.getKey() + "\": " + e.getValue())
                .collect(Collectors.joining(", ", "{", "}"));
    }

    private static UserResponse couple(Long id) {
        return new UserResponse(id, "couple@example.com", Role.COUPLE, "Nimali & Kasun", "+94771234567", "ACTIVE",
                false, Instant.parse("2026-12-20T10:00:00Z"), null, "Nimali", "Kasun");
    }

    private static UserResponse user(Long id, String email, Role role) {
        return new UserResponse(id, email, role, "Nimal Perera", "+94771234567", "ACTIVE", false,
                Instant.parse("2026-11-25T10:00:00Z"),
                role == Role.VENDOR ? VendorAccountStatus.EMAIL_NOT_VERIFIED : null);
    }
}
