package com.startmywedding.modules.auth.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.auth.dto.request.CoupleRegisterRequest;
import com.startmywedding.modules.auth.dto.request.ForgotPasswordRequest;
import com.startmywedding.modules.auth.dto.request.LoginRequest;
import com.startmywedding.modules.auth.dto.request.RegisterRequest;
import com.startmywedding.modules.auth.dto.request.ResendVerificationRequest;
import com.startmywedding.modules.auth.dto.request.ResetPasswordRequest;
import com.startmywedding.modules.auth.dto.request.VerifyEmailRequest;
import com.startmywedding.modules.auth.dto.response.AccessTokenResponse;
import com.startmywedding.modules.auth.dto.response.LoginResponse;
import com.startmywedding.modules.auth.dto.response.VerifyEmailResponse;
import com.startmywedding.modules.auth.ratelimit.AuthRateLimitedEndpoint;
import com.startmywedding.modules.auth.ratelimit.AuthRateLimiter;
import com.startmywedding.modules.auth.ratelimit.ClientIp;
import com.startmywedding.modules.auth.service.AuthService;
import com.startmywedding.modules.auth.service.RefreshTokenCookies;
import com.startmywedding.modules.user.dto.response.UserResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@Tag(name = "Auth", description = "Register, login, refresh and logout")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenCookies refreshTokenCookies;
    // SMW-106: per-IP and per-email limits, checked before AuthService so unknown emails look the same
    private final AuthRateLimiter rateLimiter;

    // Swagger text for the 429 every rate-limited endpoint can answer
    private static final String RATE_LIMIT_CODE = "code RATE_LIMIT_EXCEEDED, "
            + "message \"Too many attempts. Please try again in N seconds.\"";
    private static final String RATE_LIMITED = "Too many attempts from this IP or for this email: " + RATE_LIMIT_CODE;
    private static final String RETRY_AFTER = "Seconds to wait before trying again";

    public AuthController(AuthService authService, RefreshTokenCookies refreshTokenCookies,
            AuthRateLimiter rateLimiter) {
        this.authService = authService;
        this.refreshTokenCookies = refreshTokenCookies;
        this.rateLimiter = rateLimiter;
    }

    @Operation(summary = "Register a couple account with bride/groom names, a Sri Lankan mobile number and "
            + "accepted terms. Emails a 6-digit code; no login")
    @PostMapping("/register/couple")
    @ApiResponse(responseCode = "201", description = "Couple created, code emailed")
    @ApiResponse(responseCode = "429", description = RATE_LIMITED,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse registerCouple(@Valid @RequestBody CoupleRegisterRequest request,
            HttpServletRequest httpRequest) {
        rateLimiter.check(AuthRateLimitedEndpoint.REGISTER_COUPLE, ClientIp.of(httpRequest), request.email());
        return authService.registerCouple(request);
    }

    @Operation(summary = "Register a vendor account (user only, the vendor profile comes later). "
            + "Same email again re-applies unless approved (409) or under review (409); 429 within 60s of the last code")
    @PostMapping("/register/vendor")
    @ApiResponse(responseCode = "201", description = "Vendor user created (or re-applied), code emailed")
    @ApiResponse(responseCode = "429", description = "Code VENDOR_REAPPLY_COOLDOWN (re-apply within "
            + "60s of the last code), or " + RATE_LIMITED,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse registerVendor(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        rateLimiter.check(AuthRateLimitedEndpoint.REGISTER_VENDOR, ClientIp.of(httpRequest), request.email());
        return authService.register(request, Role.VENDOR);
    }

    @Operation(summary = "Log in; the refresh token is set as an httpOnly cookie. "
            + "403 with a code for a vendor that isn't approved yet")
    @PostMapping("/login")
    @ApiResponse(responseCode = "200", description = "Logged in; refresh cookie set",
            content = @Content(schema = @Schema(implementation = LoginResponse.class)))
    @ApiResponse(responseCode = "429", description = RATE_LIMITED,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        // Before the password check, so a limited request costs no BCrypt work
        rateLimiter.check(AuthRateLimitedEndpoint.LOGIN, ClientIp.of(httpRequest), request.email());
        AuthService.LoginResult result = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.create(result.refreshToken()).toString())
                .body(result.body());
    }

    @Operation(summary = "Get a new access token using the refresh cookie (the cookie is rotated)")
    @PostMapping("/refresh")
    public ResponseEntity<AccessTokenResponse> refresh(
            @CookieValue(name = RefreshTokenCookies.NAME, required = false) String refreshToken) {
        AuthService.RefreshResult result = authService.refresh(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.create(result.refreshToken()).toString())
                .body(result.body());
    }

    @Operation(summary = "Log out: revokes the refresh token and clears the cookie")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshTokenCookies.NAME, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.clear().toString())
                .build();
    }

    @Operation(summary = "Email a password reset link. Always 204, even for unknown emails")
    @PostMapping("/forgot-password")
    @ApiResponse(responseCode = "204", description = "Always, even for unknown emails")
    @ApiResponse(responseCode = "429", description = RATE_LIMITED,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest httpRequest) {
        rateLimiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, ClientIp.of(httpRequest), request.email());
        authService.forgotPassword(request.email());
    }

    @Operation(summary = "Set a new password with the token from the email; logs out every session")
    @PostMapping("/reset-password")
    @ApiResponse(responseCode = "204", description = "Password changed")
    @ApiResponse(responseCode = "429", description = "Too many attempts from this IP (this body has no email): "
            + RATE_LIMIT_CODE,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest httpRequest) {
        // No email in this body: IP limit only
        rateLimiter.check(AuthRateLimitedEndpoint.RESET_PASSWORD, ClientIp.of(httpRequest), null);
        authService.resetPassword(request.token(), request.newPassword());
    }

    @Operation(summary = "Verify the email with the 6-digit code from the email. 204 (also if already verified); "
            + "a vendor gets 200 {applicationToken, expiresIn} for the application form")
    @PostMapping("/verify-email")
    @ApiResponse(responseCode = "200", description = "Vendor verified: application token for the form",
            content = @Content(schema = @Schema(implementation = VerifyEmailResponse.class)))
    @ApiResponse(responseCode = "204", description = "Verified (also if already verified)")
    @ApiResponse(responseCode = "429", description = RATE_LIMITED,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<VerifyEmailResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
            HttpServletRequest httpRequest) {
        rateLimiter.check(AuthRateLimitedEndpoint.VERIFY_EMAIL, ClientIp.of(httpRequest), request.email());
        return authService.verifyEmail(request.email(), request.code())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "Email a new 6-digit code. Always 204 (also for unknown or verified emails); "
            + "429 + Retry-After within 60 seconds of the last code")
    @PostMapping("/resend-verification")
    @ApiResponse(responseCode = "204", description = "Always (also for unknown or verified emails)")
    @ApiResponse(responseCode = "429", description = "Code RESEND_COOLDOWN (a code was sent under 60s ago), or "
            + RATE_LIMITED,
            headers = @Header(name = "Retry-After", description = RETRY_AFTER, schema = @Schema(type = "integer")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendVerification(@Valid @RequestBody ResendVerificationRequest request,
            HttpServletRequest httpRequest) {
        // Runs before the 60 s cooldown, which still answers RESEND_COOLDOWN under the limit
        rateLimiter.check(AuthRateLimitedEndpoint.RESEND_VERIFICATION, ClientIp.of(httpRequest), request.email());
        authService.resendVerification(request.email());
    }

    /**
     * Any 403 from these endpoints (disabled account, vendor not approved) also deletes the refresh cookie,
     * so a refused session can't be retried with it. Same JSON as GlobalExceptionHandler, plus the cookie.
     */
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.clear().toString())
                .body(ErrorResponse.withCode(HttpStatus.FORBIDDEN, ex.getMessage(), request.getRequestURI(),
                        ex.getCode()));
    }

    @Operation(summary = "The logged-in user")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return authService.me(user.id());
    }
}
