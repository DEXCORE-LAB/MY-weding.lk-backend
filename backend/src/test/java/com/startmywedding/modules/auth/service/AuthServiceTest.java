package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.common.security.JwtProperties;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.dto.request.LoginRequest;
import com.startmywedding.modules.auth.dto.request.RegisterRequest;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.service.UserService;

/**
 * Login and refresh rules. Real BCrypt and JwtService, mocked user and refresh-token services.
 */
class AuthServiceTest {

    private static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";

    // Strength 4 keeps the test fast; the app uses the default (10).
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final JwtService jwtService = new JwtService(new JwtProperties(TEST_SECRET, Duration.ofMinutes(15)));
    private final UserService userService = mock(UserService.class);
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final PasswordResetService passwordResetService = mock(PasswordResetService.class);
    private final EmailVerificationService emailVerificationService = mock(EmailVerificationService.class);
    private final EmailService emailService = mock(EmailService.class);
    private final AuthProperties authProperties = new AuthProperties(Duration.ofDays(7), false, Duration.ofMinutes(30),
            Duration.ofMinutes(10), 5, Duration.ofSeconds(60), "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==");
    private final AuthService authService = new AuthService(userService, refreshTokenService, passwordResetService,
            emailVerificationService, emailService, jwtService, passwordEncoder, authProperties, "http://localhost:5173");

    private final String passwordHash = passwordEncoder.encode("Password1");

    // ---- login ----

    @Test
    void loginWithCorrectPasswordReturnsTokens() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(refreshTokenService.create(1L)).thenReturn("raw-refresh-token");

        AuthService.LoginResult result = authService.login(new LoginRequest("couple@example.com", "Password1"));

        assertThat(result.refreshToken()).isEqualTo("raw-refresh-token");
        assertThat(result.body().expiresIn()).isEqualTo(900);
        assertThat(result.body().user().role()).isEqualTo(Role.COUPLE);
        assertThat(jwtService.parse(result.body().accessToken()))
                .contains(new AuthenticatedUser(1L, "couple@example.com", Role.COUPLE));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSame401() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(userService.findAccountByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "WrongPassword1")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "Password1")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void disabledAccountWithCorrectPasswordReturns403() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "Password1")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Account is disabled");
    }

    @Test
    void disabledAccountWithWrongPasswordStillReturns401() {
        // A 403 here would tell an attacker the account exists.
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "WrongPassword1")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void tooLongPasswordIsJustInvalid() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "a1".repeat(40))))
                .isInstanceOf(UnauthorizedException.class);
    }

    // ---- refresh ----

    @Test
    void refreshReturnsNewAccessTokenAndNewRefreshToken() {
        when(refreshTokenService.consume("old-refresh-token")).thenReturn(1L);
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(refreshTokenService.create(1L)).thenReturn("new-refresh-token");

        AuthService.RefreshResult result = authService.refresh("old-refresh-token");

        assertThat(result.refreshToken()).isEqualTo("new-refresh-token");
        assertThat(jwtService.parse(result.body().accessToken())).isPresent();
        assertThat(result.body().expiresIn()).isEqualTo(900);
    }

    @Test
    void refreshForDisabledUserRevokesEverythingAndReturns403() {
        when(refreshTokenService.consume("old-refresh-token")).thenReturn(1L);
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.refresh("old-refresh-token"))
                .isInstanceOf(ForbiddenException.class);
        verify(refreshTokenService).revokeAllForUser(1L);
        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void refreshWithBadTokenReturns401() {
        when(refreshTokenService.consume("bad"))
                .thenThrow(new UnauthorizedException(RefreshTokenService.INVALID_REFRESH_TOKEN));

        assertThatThrownBy(() -> authService.refresh("bad"))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid or expired refresh token");
    }

    // ---- forgot password ----

    @Test
    void forgotPasswordForUnknownEmailDoesNothing() {
        when(userService.findAccountByEmail("nobody@example.com")).thenReturn(Optional.empty());

        authService.forgotPassword("nobody@example.com");

        verifyNoInteractions(passwordResetService, emailService);
    }

    @Test
    void forgotPasswordForDisabledAccountDoesNothing() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(false)));

        authService.forgotPassword("couple@example.com");

        verifyNoInteractions(passwordResetService, emailService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void forgotPasswordForActiveUserEmailsALinkWithTheToken() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(passwordResetService.createToken(1L)).thenReturn("raw-reset-token");

        authService.forgotPassword("couple@example.com");

        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq("couple@example.com"), eq("Reset your Start My Wedding password"),
                eq("password-reset"), model.capture());
        assertThat(model.getValue())
                .containsEntry("fullName", "Nimal Perera")
                .containsEntry("resetLink", "http://localhost:5173/reset-password?token=raw-reset-token")
                .containsEntry("expiresInMinutes", 30L);
    }

    @Test
    void forgotPasswordStillEndsNormallyWhenTheEmailFails() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(passwordResetService.createToken(1L)).thenReturn("raw-reset-token");
        doThrow(new IllegalStateException("SMTP down")).when(emailService).send(anyString(), anyString(),
                anyString(), any());

        authService.forgotPassword("couple@example.com");

        verify(passwordResetService).createToken(1L);
    }

    @Test
    void resetLinkHandlesATrailingSlashInTheFrontendUrl() {
        AuthService withSlash = new AuthService(userService, refreshTokenService, passwordResetService,
                emailVerificationService, emailService, jwtService, passwordEncoder, authProperties, "https://smw.example/");
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(passwordResetService.createToken(1L)).thenReturn("abc_-XYZ");

        withSlash.forgotPassword("couple@example.com");

        verify(emailService).send(anyString(), anyString(), anyString(),
                eq(Map.of("fullName", "Nimal Perera",
                        "resetLink", "https://smw.example/reset-password?token=abc_-XYZ",
                        "expiresInMinutes", 30L)));
    }

    // ---- reset password ----

    @Test
    void resetPasswordChangesItThenLogsOutEverywhere() {
        when(passwordResetService.consume("raw-reset-token")).thenReturn(1L);
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));

        authService.resetPassword("raw-reset-token", "NewPassword2");

        InOrder order = inOrder(passwordResetService, userService, refreshTokenService);
        order.verify(passwordResetService).consume("raw-reset-token");
        order.verify(userService).changePassword(1L, "NewPassword2");
        order.verify(refreshTokenService).revokeAllForUser(1L);
    }

    @Test
    void resetPasswordWithBadTokenChangesNothing() {
        when(passwordResetService.consume("bad"))
                .thenThrow(new BadRequestException(PasswordResetService.INVALID_RESET_LINK));

        assertThatThrownBy(() -> authService.resetPassword("bad", "NewPassword2"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("This reset link is invalid or has expired");
        verify(userService, never()).changePassword(anyLong(), anyString());
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void resetPasswordForDisabledAccountIsRejectedWithTheSameMessage() {
        when(passwordResetService.consume("raw-reset-token")).thenReturn(1L);
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.resetPassword("raw-reset-token", "NewPassword2"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PasswordResetService.INVALID_RESET_LINK);
        verify(userService, never()).changePassword(anyLong(), anyString());
        verifyNoInteractions(refreshTokenService);
    }

    // ---- verify email ----

    @Test
    void verifyEmailUsesTheLinkAndMarksTheUserVerified() {
        when(emailVerificationService.findUserId("raw-verify-token")).thenReturn(Optional.of(1L));
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(false));

        authService.verifyEmail("raw-verify-token");

        InOrder order = inOrder(emailVerificationService, userService);
        order.verify(emailVerificationService).consume("raw-verify-token");
        order.verify(userService).markEmailVerified(1L);
    }

    @Test
    void verifyEmailWhenAlreadyVerifiedIsFine() {
        // Even a used or expired link of a verified user just answers 204
        when(emailVerificationService.findUserId("old-link")).thenReturn(Optional.of(1L));
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));

        authService.verifyEmail("old-link");

        verify(emailVerificationService, never()).consume(anyString());
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void verifyEmailWithUnknownLinkReturns400() {
        when(emailVerificationService.findUserId("bad")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verifyEmail("bad"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("This verification link is invalid or has expired");
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void verifyEmailWithUsedOrExpiredLinkOfUnverifiedUserReturns400() {
        when(emailVerificationService.findUserId("expired")).thenReturn(Optional.of(1L));
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(false));
        when(emailVerificationService.consume("expired"))
                .thenThrow(new BadRequestException(EmailVerificationService.INVALID_VERIFICATION_LINK));

        assertThatThrownBy(() -> authService.verifyEmail("expired"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EmailVerificationService.INVALID_VERIFICATION_LINK);
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void verifyEmailForDisabledAccountReturns400() {
        when(emailVerificationService.findUserId("raw-verify-token")).thenReturn(Optional.of(1L));
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.verifyEmail("raw-verify-token"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EmailVerificationService.INVALID_VERIFICATION_LINK);
        verify(emailVerificationService, never()).consume(anyString());
        verify(userService, never()).markEmailVerified(anyLong());
    }

    // ---- resend verification ----

    @Test
    @SuppressWarnings("unchecked")
    void resendSendsANewCodeToAnUnverifiedUser() {
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(false));
        when(emailVerificationService.createCode(1L)).thenReturn("042913");

        authService.resendVerification(1L);

        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq("couple@example.com"), eq("Your Start My Wedding verification code"),
                eq("verify-email"), model.capture());
        assertThat(model.getValue()).containsEntry("code", "042913");
    }

    @Test
    void resendForVerifiedUserSendsNothing() {
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));

        authService.resendVerification(1L);

        verifyNoInteractions(emailVerificationService, emailService);
    }

    @Test
    void resendForDisabledUserReturns403() {
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.resendVerification(1L))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Account is disabled");
        verifyNoInteractions(emailVerificationService, emailService);
    }

    @Test
    void resendForDeletedUserReturns401() {
        when(userService.findAccountById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.resendVerification(1L))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(emailVerificationService, emailService);
    }

    // ---- register ----

    @Test
    void registerPassesTheRoleFromTheEndpoint() {
        RegisterRequest request = new RegisterRequest("vendor@example.com", "Password1", "Saman Studio", null);
        when(userService.createUser(any(), any(), any(), any(), any()))
                .thenReturn(registered(2L, "vendor@example.com", "Saman Studio", Role.VENDOR));

        authService.register(request, Role.VENDOR);

        verify(userService).createUser(eq("vendor@example.com"), eq("Password1"), eq("Saman Studio"), any(),
                eq(Role.VENDOR));
    }

    @Test
    @SuppressWarnings("unchecked")
    void registerEmailsTheCodeWithoutALink() {
        RegisterRequest request = new RegisterRequest("couple@example.com", "Password1", "Nimal Perera", null);
        UserResponse created = registered(1L, "couple@example.com", "Nimal Perera", Role.COUPLE);
        when(userService.createUser(any(), any(), any(), any(), any())).thenReturn(created);
        when(emailVerificationService.createCode(1L)).thenReturn("042913");

        UserResponse result = authService.register(request, Role.COUPLE);

        assertThat(result).isEqualTo(created);
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq("couple@example.com"), eq("Your Start My Wedding verification code"),
                eq("verify-email"), model.capture());
        // Exactly these three, so no link sneaks back in
        assertThat(model.getValue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "fullName", "Nimal Perera",
                "code", "042913",
                "expiresInMinutes", 10L));
    }

    @Test
    void registerNeverLogsTheCode() {
        RegisterRequest request = new RegisterRequest("couple@example.com", "Password1", "Nimal Perera", null);
        when(userService.createUser(any(), any(), any(), any(), any()))
                .thenReturn(registered(1L, "couple@example.com", "Nimal Perera", Role.COUPLE));
        when(emailVerificationService.createCode(1L)).thenReturn("042913");
        // Also the failure path, which logs a warning
        doThrow(new IllegalStateException("SMTP down 042913")).when(emailService).send(anyString(), anyString(),
                anyString(), any());

        Logger logger = (Logger) LoggerFactory.getLogger(AuthService.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            authService.register(request, Role.COUPLE);
        } finally {
            logger.detachAppender(logs);
        }

        assertThat(logs.list).isNotEmpty();
        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(message -> message.contains("042913"));
    }

    @Test
    void registerCodeIsMadeOnlyAfterTheUserExists() {
        RegisterRequest request = new RegisterRequest("vendor@example.com", "Password1", "Saman Studio", null);
        when(userService.createUser(any(), any(), any(), any(), any()))
                .thenReturn(registered(2L, "vendor@example.com", "Saman Studio", Role.VENDOR));
        when(emailVerificationService.createCode(2L)).thenReturn("042913");

        authService.register(request, Role.VENDOR);

        InOrder order = inOrder(userService, emailVerificationService, emailService);
        order.verify(userService).createUser(any(), any(), any(), any(), any());
        order.verify(emailVerificationService).createCode(2L);
        order.verify(emailService).send(eq("vendor@example.com"), anyString(), eq("verify-email"), any());
    }

    @Test
    void registerStillSucceedsWhenTheCodeCantBeSaved() {
        RegisterRequest request = new RegisterRequest("couple@example.com", "Password1", "Nimal Perera", null);
        UserResponse created = registered(1L, "couple@example.com", "Nimal Perera", Role.COUPLE);
        when(userService.createUser(any(), any(), any(), any(), any())).thenReturn(created);
        when(emailVerificationService.createCode(1L)).thenThrow(new IllegalStateException("DB hiccup"));

        assertThat(authService.register(request, Role.COUPLE)).isEqualTo(created);
        verifyNoInteractions(emailService);
    }

    @Test
    void registerStillSucceedsWhenTheEmailFails() {
        RegisterRequest request = new RegisterRequest("couple@example.com", "Password1", "Nimal Perera", null);
        UserResponse created = registered(1L, "couple@example.com", "Nimal Perera", Role.COUPLE);
        when(userService.createUser(any(), any(), any(), any(), any())).thenReturn(created);
        when(emailVerificationService.createCode(1L)).thenReturn("042913");
        doThrow(new IllegalStateException("SMTP down")).when(emailService).send(anyString(), anyString(),
                anyString(), any());

        assertThat(authService.register(request, Role.COUPLE)).isEqualTo(created);
    }

    @Test
    void failedRegistrationSendsNothing() {
        RegisterRequest request = new RegisterRequest("couple@example.com", "Password1", "Nimal Perera", null);
        when(userService.createUser(any(), any(), any(), any(), any()))
                .thenThrow(new DuplicateResourceException("Email already registered"));

        assertThatThrownBy(() -> authService.register(request, Role.COUPLE))
                .hasMessage("Email already registered");
        verifyNoInteractions(emailVerificationService, emailService);
    }

    @Test
    void adminsCantRegister() {
        RegisterRequest request = new RegisterRequest("admin@example.com", "Password1", "Admin", null);

        assertThatThrownBy(() -> authService.register(request, Role.ADMIN))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userService, never()).createUser(any(), any(), any(), any(), any());
        verifyNoInteractions(emailVerificationService, emailService);
    }

    private static UserResponse profile(boolean emailVerified) {
        return new UserResponse(1L, "couple@example.com", Role.COUPLE, "Nimal Perera", null, "ACTIVE",
                emailVerified, Instant.parse("2026-12-03T10:00:00Z"));
    }

    private static UserResponse registered(Long id, String email, String fullName, Role role) {
        return new UserResponse(id, email, role, fullName, null, "ACTIVE", false,
                Instant.parse("2026-12-03T10:00:00Z"));
    }

    private UserAccount account(boolean active) {
        return new UserAccount(1L, "couple@example.com", passwordHash, Role.COUPLE, "Nimal Perera", active);
    }
}
