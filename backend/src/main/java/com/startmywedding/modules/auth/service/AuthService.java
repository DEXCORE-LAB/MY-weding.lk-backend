package com.startmywedding.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.dto.request.LoginRequest;
import com.startmywedding.modules.auth.dto.request.RegisterRequest;
import com.startmywedding.modules.auth.dto.response.AccessTokenResponse;
import com.startmywedding.modules.auth.dto.response.LoginResponse;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.service.UserService;

@Service
public class AuthService {

    // Same message for unknown email and wrong password, so nobody can test which emails exist.
    public static final String INVALID_CREDENTIALS = "Invalid email or password";
    public static final String ACCOUNT_DISABLED = "Account is disabled";

    static final String RESET_EMAIL_SUBJECT = "Reset your Start My Wedding password";
    static final String RESET_EMAIL_TEMPLATE = "password-reset";
    static final String VERIFY_EMAIL_SUBJECT = "Your Start My Wedding verification code";
    static final String VERIFY_EMAIL_TEMPLATE = "verify-email";

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserService userService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final EmailService emailService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties properties;
    private final String frontendUrl;

    // Checked against for unknown emails, so they take as long as a wrong password.
    private final String dummyPasswordHash;

    public AuthService(UserService userService, RefreshTokenService refreshTokenService,
            PasswordResetService passwordResetService, EmailVerificationService emailVerificationService,
            EmailService emailService, JwtService jwtService,
            PasswordEncoder passwordEncoder, AuthProperties properties,
            @Value("${app.frontend-url}") String frontendUrl) {
        this.userService = userService;
        this.refreshTokenService = refreshTokenService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.emailService = emailService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.frontendUrl = frontendUrl;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * No @Transactional: createUser has committed the user before the verification code is made.
     */
    public UserResponse register(RegisterRequest request, Role role) {
        // Admins are never created through registration.
        if (role == Role.ADMIN) {
            throw new IllegalArgumentException("Admins can't register");
        }
        UserResponse user = userService.createUser(request.email(), request.password(), request.fullName(),
                request.phone(), role);
        sendVerificationEmail(user.id(), user.email(), user.fullName());
        return user;
    }

    @Transactional
    public LoginResult login(LoginRequest request) {
        Optional<UserAccount> account = userService.findAccountByEmail(request.email());

        if (request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            // Longer than any password we accept, so it can't be right.
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }
        String hash = account.map(UserAccount::passwordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (account.isEmpty() || !passwordMatches) {
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }

        UserAccount user = account.get();
        // Only checked after the password, otherwise the 403 would reveal the account exists.
        if (!user.active()) {
            throw new ForbiddenException(ACCOUNT_DISABLED);
        }

        String accessToken = jwtService.generateAccessToken(user.id(), user.email(), user.role());
        String refreshToken = refreshTokenService.create(user.id());
        LoginResponse body = new LoginResponse(accessToken, expiresInSeconds(),
                new LoginResponse.LoggedInUser(user.id(), user.email(), user.role(), user.fullName()));
        return new LoginResult(body, refreshToken);
    }

    // Revokes made during a failed refresh (reuse, disabled user) must still be saved.
    @Transactional(noRollbackFor = { UnauthorizedException.class, ForbiddenException.class })
    public RefreshResult refresh(String rawRefreshToken) {
        Long userId = refreshTokenService.consume(rawRefreshToken);

        UserAccount user = userService.findAccountById(userId)
                .orElseThrow(() -> new UnauthorizedException(RefreshTokenService.INVALID_REFRESH_TOKEN));
        if (!user.active()) {
            refreshTokenService.revokeAllForUser(userId);
            throw new ForbiddenException(ACCOUNT_DISABLED);
        }

        String accessToken = jwtService.generateAccessToken(user.id(), user.email(), user.role());
        String newRefreshToken = refreshTokenService.create(user.id());
        return new RefreshResult(new AccessTokenResponse(accessToken, expiresInSeconds()), newRefreshToken);
    }

    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    public UserResponse me(Long userId) {
        return userService.getById(userId);
    }

    /**
     * Always ends the same way for the caller (204), so nobody can test which emails exist.
     * Only active users get a link. No @Transactional: the token is saved before the email goes out.
     */
    public void forgotPassword(String email) {
        Optional<UserAccount> account = userService.findAccountByEmail(email);
        if (account.isEmpty() || !account.get().active()) {
            return;
        }
        UserAccount user = account.get();
        String rawToken = passwordResetService.createToken(user.id());

        try {
            emailService.send(user.email(), RESET_EMAIL_SUBJECT, RESET_EMAIL_TEMPLATE, Map.of(
                    "fullName", user.fullName(),
                    "resetLink", resetLink(rawToken),
                    "expiresInMinutes", properties.passwordResetTokenExpiration().toMinutes()));
            log.info("Password reset link requested for user {}", user.id());
        } catch (RuntimeException ex) {
            // EmailService shouldn't throw, but the answer must stay the same if it does
            log.warn("Password reset email for user {} failed: {}", user.id(), ex.getClass().getSimpleName());
        }
    }

    /**
     * Sets the new password, uses up the link and logs the user out everywhere.
     */
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        Long userId = passwordResetService.consume(rawToken);

        // A disabled account can't change anything, even with a link sent before
        boolean active = userService.findAccountById(userId).map(UserAccount::active).orElse(false);
        if (!active) {
            throw new BadRequestException(PasswordResetService.INVALID_RESET_LINK);
        }

        userService.changePassword(userId, newPassword);
        refreshTokenService.revokeAllForUser(userId);
        log.info("Password reset for user {}; all sessions revoked", userId);
    }

    // Never fails the caller: the account exists either way, and the user can ask for a new code.
    // Logs only the user id, never the code.
    private void sendVerificationEmail(Long userId, String email, String fullName) {
        try {
            String code = emailVerificationService.createCode(userId);
            emailService.send(email, VERIFY_EMAIL_SUBJECT, VERIFY_EMAIL_TEMPLATE, Map.of(
                    "fullName", fullName,
                    "code", code,
                    "expiresInMinutes", properties.emailVerificationCodeExpiration().toMinutes()));
            log.info("Verification code emailed for user {}", userId);
        } catch (RuntimeException ex) {
            log.warn("Verification email for user {} failed: {}", userId, ex.getClass().getSimpleName());
        }
    }

    /**
     * Verifies the email of the link's owner. Already verified → nothing to do (the caller answers 204).
     * Unknown, used or expired links and disabled accounts → 400.
     */
    @Transactional
    public void verifyEmail(String rawToken) {
        Long userId = emailVerificationService.findUserId(rawToken)
                .orElseThrow(() -> new BadRequestException(EmailVerificationService.INVALID_VERIFICATION_LINK));

        // Same rule as password reset: a disabled account can't change anything
        boolean active = userService.findAccountById(userId).map(UserAccount::active).orElse(false);
        if (!active) {
            throw new BadRequestException(EmailVerificationService.INVALID_VERIFICATION_LINK);
        }
        // Clicked twice, or opened an old link after verifying: not an error
        if (userService.getById(userId).emailVerified()) {
            return;
        }

        emailVerificationService.consume(rawToken);
        userService.markEmailVerified(userId);
        log.info("Email verified for user {}", userId);
    }

    /**
     * Logged-in user asks for a new link. Already verified → no email. Older links stop working.
     */
    public void resendVerification(Long userId) {
        UserAccount user = userService.findAccountById(userId)
                .orElseThrow(() -> new UnauthorizedException(SecurityErrorHandler.AUTHENTICATION_REQUIRED_MESSAGE));
        // Their access token may still work for a few minutes after being disabled
        if (!user.active()) {
            throw new ForbiddenException(ACCOUNT_DISABLED);
        }
        if (userService.getById(userId).emailVerified()) {
            return;
        }
        sendVerificationEmail(user.id(), user.email(), user.fullName());
    }

    // e.g. http://localhost:5173/reset-password?token=abc
    private String resetLink(String rawToken) {
        return frontendLink("/reset-password", rawToken);
    }

    // Base for links in emails (password reset); email verification uses a code, no link
    private String frontendLink(String path, String rawToken) {
        return UriComponentsBuilder.fromUriString(frontendUrl)
                .path(path)
                .queryParam("token", rawToken)
                .encode()
                .build()
                .toUriString();
    }

    private long expiresInSeconds() {
        return jwtService.getAccessTokenExpiration().toSeconds();
    }

    // The controller puts refreshToken into the cookie, body goes into the JSON.
    public record LoginResult(LoginResponse body, String refreshToken) {
    }

    public record RefreshResult(AccessTokenResponse body, String refreshToken) {
    }
}
