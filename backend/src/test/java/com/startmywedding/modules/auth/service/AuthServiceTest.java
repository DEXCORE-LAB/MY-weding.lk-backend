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
import static org.mockito.Mockito.times;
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
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.TooManyRequestsException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.common.security.JwtProperties;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.dto.request.CoupleRegisterRequest;
import com.startmywedding.modules.auth.dto.request.LoginRequest;
import com.startmywedding.modules.auth.dto.request.RegisterRequest;
import com.startmywedding.modules.auth.dto.response.VerifyEmailResponse;
import com.startmywedding.modules.auth.service.EmailVerificationService.VerifyResult;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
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
    private final VendorApplicationTokenService vendorApplicationTokenService = mock(VendorApplicationTokenService.class);
    private final EmailService emailService = mock(EmailService.class);
    private final AuthProperties authProperties = new AuthProperties(Duration.ofDays(7), false, Duration.ofMinutes(30),
            Duration.ofMinutes(10), 5, Duration.ofSeconds(60), "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==",
            Duration.ofMinutes(60));
    private final AuthService authService = new AuthService(userService, refreshTokenService, passwordResetService,
            emailVerificationService, vendorApplicationTokenService, emailService, jwtService, passwordEncoder,
            authProperties, "http://localhost:5173");

    private final String passwordHash = passwordEncoder.encode("Password1");

    // ---- login ----

    @Test
    void loginWithCorrectPasswordReturnsTokens() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));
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
        when(userService.getById(1L)).thenReturn(profile(true));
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

    // ---- vendors: login and refresh only once approved (SMW-90) ----

    @Test
    void approvedVendorLogsIn() {
        when(userService.findAccountByEmail("vendor@example.com"))
                .thenReturn(Optional.of(vendorAccount(true, VendorAccountStatus.APPROVED)));
        when(refreshTokenService.create(2L)).thenReturn("raw-refresh-token");

        AuthService.LoginResult result = authService.login(new LoginRequest("vendor@example.com", "Password1"));

        assertThat(result.body().user().role()).isEqualTo(Role.VENDOR);
        assertThat(result.refreshToken()).isEqualTo("raw-refresh-token");
        // Vendors keep their own status rule; the couple email check never runs for them
        verify(userService, never()).getById(anyLong());
    }

    @Test
    void vendorNotApprovedGets403WithTheRightCodeAndNoTokens() {
        assertVendorLoginBlocked(VendorAccountStatus.EMAIL_NOT_VERIFIED, "VENDOR_REGISTRATION_INCOMPLETE",
                "Your vendor registration isn't finished. Register again with this email to continue.");
        assertVendorLoginBlocked(VendorAccountStatus.APPLICATION_NOT_SUBMITTED, "VENDOR_REGISTRATION_INCOMPLETE",
                "Your vendor registration isn't finished. Register again with this email to continue.");
        assertVendorLoginBlocked(VendorAccountStatus.PENDING_REVIEW, "VENDOR_PENDING_REVIEW",
                "Your application is under review. We'll email you when it's decided.");
        assertVendorLoginBlocked(VendorAccountStatus.REJECTED, "VENDOR_REJECTED",
                "Your application was not approved. Check your email for the reasons, then register again to re-apply.");
        // No status at all (hand-made row): fail closed
        assertVendorLoginBlocked(null, "VENDOR_REGISTRATION_INCOMPLETE",
                "Your vendor registration isn't finished. Register again with this email to continue.");

        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void vendorWithWrongPasswordGetsThePlain401SoTheStatusCantBeProbed() {
        for (VendorAccountStatus status : VendorAccountStatus.values()) {
            when(userService.findAccountByEmail("vendor@example.com"))
                    .thenReturn(Optional.of(vendorAccount(true, status)));

            assertThatThrownBy(() -> authService.login(new LoginRequest("vendor@example.com", "WrongPassword1")))
                    .as(status.name())
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessage("Invalid email or password");
        }
    }

    @Test
    void disabledVendorGetsAccountDisabledWithoutACode() {
        when(userService.findAccountByEmail("vendor@example.com"))
                .thenReturn(Optional.of(vendorAccount(false, VendorAccountStatus.REJECTED)));

        assertThatThrownBy(() -> authService.login(new LoginRequest("vendor@example.com", "Password1")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Account is disabled")
                .satisfies(ex -> assertThat(((ForbiddenException) ex).getCode()).isNull());
    }

    // ---- couples: login and refresh only once the email is verified (SMW-94) ----

    @Test
    void unverifiedCoupleGets403EmailNotVerifiedAndNoTokens() {
        unverifiedActiveUser();

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "Password1")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Please verify your email before logging in.")
                .satisfies(ex -> assertThat(((ForbiddenException) ex).getCode()).isEqualTo("EMAIL_NOT_VERIFIED"));
        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void unverifiedCoupleWithWrongPasswordGetsThePlain401() {
        // The 403 must not reveal the verification status before the password is checked
        unverifiedActiveUser();

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "WrongPassword1")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
        verify(userService, never()).getById(anyLong());
    }

    @Test
    void disabledUnverifiedCoupleGetsAccountDisabledFirst() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(false)));
        when(userService.getById(1L)).thenReturn(profile(false));

        assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "Password1")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Account is disabled")
                .satisfies(ex -> assertThat(((ForbiddenException) ex).getCode()).isNull());
    }

    @Test
    void verifiedCoupleLogsIn() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));
        when(refreshTokenService.create(1L)).thenReturn("raw-refresh-token");

        assertThat(authService.login(new LoginRequest("couple@example.com", "Password1")).refreshToken())
                .isEqualTo("raw-refresh-token");
    }

    @Test
    void adminIsNeverCheckedForEmailVerification() {
        when(userService.findAccountByEmail("admin@example.com")).thenReturn(Optional.of(
                new UserAccount(3L, "admin@example.com", passwordHash, Role.ADMIN, "Admin", true)));
        when(refreshTokenService.create(3L)).thenReturn("raw-refresh-token");

        assertThat(authService.login(new LoginRequest("admin@example.com", "Password1")).refreshToken())
                .isEqualTo("raw-refresh-token");
        verify(userService, never()).getById(anyLong());
    }

    @Test
    void unverifiedCoupleLoginLogsOnlyTheUserId() {
        unverifiedActiveUser();
        Logger logger = (Logger) LoggerFactory.getLogger(AuthService.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            assertThatThrownBy(() -> authService.login(new LoginRequest("couple@example.com", "Password1")))
                    .isInstanceOf(ForbiddenException.class);
        } finally {
            logger.detachAppender(logs);
        }

        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Login refused for unverified couple user 1")
                .noneMatch(line -> line.contains("couple@example.com") || line.contains("Nimal"));
    }

    @Test
    void refreshForAnUnverifiedCoupleRevokesEverythingAndReturns403WithTheCode() {
        when(refreshTokenService.consume("old-refresh-token")).thenReturn(1L);
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(false));

        assertThatThrownBy(() -> authService.refresh("old-refresh-token"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Please verify your email before logging in.")
                .satisfies(ex -> assertThat(((ForbiddenException) ex).getCode()).isEqualTo("EMAIL_NOT_VERIFIED"));
        verify(refreshTokenService).revokeAllForUser(1L);
        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void refreshForAVerifiedCoupleRevokesNothing() {
        when(refreshTokenService.consume("old-refresh-token")).thenReturn(1L);
        when(userService.findAccountById(1L)).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));
        when(refreshTokenService.create(1L)).thenReturn("new-refresh-token");

        assertThat(authService.refresh("old-refresh-token").refreshToken()).isEqualTo("new-refresh-token");
        verify(refreshTokenService, never()).revokeAllForUser(anyLong());
    }

    @Test
    void refreshForANotApprovedVendorRevokesEverythingAndReturns403WithTheCode() {
        when(refreshTokenService.consume("old-refresh-token")).thenReturn(2L);
        when(userService.findAccountById(2L))
                .thenReturn(Optional.of(vendorAccount(true, VendorAccountStatus.REJECTED)));

        assertThatThrownBy(() -> authService.refresh("old-refresh-token"))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(ex -> assertThat(((ForbiddenException) ex).getCode()).isEqualTo("VENDOR_REJECTED"));
        verify(refreshTokenService).revokeAllForUser(2L);
        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void refreshForAnApprovedVendorWorks() {
        when(refreshTokenService.consume("old-refresh-token")).thenReturn(2L);
        when(userService.findAccountById(2L))
                .thenReturn(Optional.of(vendorAccount(true, VendorAccountStatus.APPROVED)));
        when(refreshTokenService.create(2L)).thenReturn("new-refresh-token");

        assertThat(authService.refresh("old-refresh-token").refreshToken()).isEqualTo("new-refresh-token");
        verify(refreshTokenService, never()).revokeAllForUser(anyLong());
    }

    @Test
    void refreshKeepsItsRevokesWhenItReturns403() throws Exception {
        // The revoke above must be saved even though a 403 is thrown
        Transactional tx = AuthService.class.getMethod("refresh", String.class).getAnnotation(Transactional.class);
        assertThat(tx.noRollbackFor()).contains(ForbiddenException.class);
    }

    private void assertVendorLoginBlocked(VendorAccountStatus status, String code, String message) {
        when(userService.findAccountByEmail("vendor@example.com")).thenReturn(Optional.of(vendorAccount(true, status)));

        assertThatThrownBy(() -> authService.login(new LoginRequest("vendor@example.com", "Password1")))
                .as(String.valueOf(status))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(message)
                .satisfies(ex -> assertThat(((ForbiddenException) ex).getCode()).isEqualTo(code));
    }

    private UserAccount vendorAccount(boolean active, VendorAccountStatus status) {
        return new UserAccount(2L, "vendor@example.com", passwordHash, Role.VENDOR, "Saman Studio", active, status);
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
                emailVerificationService, vendorApplicationTokenService, emailService, jwtService, passwordEncoder,
                authProperties, "https://smw.example/");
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

    // ---- verify email (SMW-89 codes) ----

    @Test
    void rightCodeVerifiesTheEmail() {
        unverifiedActiveUser();
        when(emailVerificationService.verify(1L, "042913")).thenReturn(VerifyResult.VERIFIED);

        // A couple gets no application token: 204
        assertThat(authService.verifyEmail("couple@example.com", "042913")).isEmpty();

        verify(emailVerificationService).verify(1L, "042913");
        verifyNoInteractions(vendorApplicationTokenService);
    }

    // ---- verify: vendors get the application token (SMW-90) ----

    @Test
    void vendorWithTheRightCodeGetsAnApplicationToken() {
        unverifiedVendor();
        when(emailVerificationService.verify(2L, "042913")).thenReturn(VerifyResult.VERIFIED);
        when(vendorApplicationTokenService.createToken(2L)).thenReturn("raw-application-token");
        when(vendorApplicationTokenService.expiresInSeconds()).thenReturn(3600L);

        assertThat(authService.verifyEmail("vendor@example.com", "042913"))
                .contains(new VerifyEmailResponse("raw-application-token", 3600));

        // The token only after the code was accepted
        InOrder order = inOrder(emailVerificationService, vendorApplicationTokenService);
        order.verify(emailVerificationService).verify(2L, "042913");
        order.verify(vendorApplicationTokenService).createToken(2L);
    }

    @Test
    void vendorWithAWrongOrLockedCodeGetsNoToken() {
        unverifiedVendor();
        when(emailVerificationService.verify(2L, "111111")).thenReturn(VerifyResult.INVALID);
        when(emailVerificationService.verify(2L, "222222")).thenReturn(VerifyResult.LOCKED);

        assertThatThrownBy(() -> authService.verifyEmail("vendor@example.com", "111111"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> authService.verifyEmail("vendor@example.com", "222222"))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(vendorApplicationTokenService);
    }

    @Test
    void alreadyVerifiedVendorGetsNoTokenBecauseNoCodeWasChecked() {
        when(userService.findAccountByEmail("vendor@example.com")).thenReturn(Optional.of(
                vendorAccount(true, VendorAccountStatus.APPLICATION_NOT_SUBMITTED)));
        when(userService.getById(2L)).thenReturn(vendorProfile(true));

        assertThat(authService.verifyEmail("vendor@example.com", "000000")).isEmpty();
        verifyNoInteractions(emailVerificationService, vendorApplicationTokenService);
    }

    private void unverifiedVendor() {
        when(userService.findAccountByEmail("vendor@example.com")).thenReturn(Optional.of(
                vendorAccount(true, VendorAccountStatus.EMAIL_NOT_VERIFIED)));
        when(userService.getById(2L)).thenReturn(vendorProfile(false));
    }

    private static UserResponse vendorProfile(boolean emailVerified) {
        return new UserResponse(2L, "vendor@example.com", Role.VENDOR, "Saman Studio", null, "ACTIVE",
                emailVerified, Instant.parse("2026-12-03T10:00:00Z"),
                emailVerified ? VendorAccountStatus.APPLICATION_NOT_SUBMITTED : VendorAccountStatus.EMAIL_NOT_VERIFIED);
    }

    @Test
    void wrongCodeReturns400InvalidOrExpired() {
        unverifiedActiveUser();
        when(emailVerificationService.verify(1L, "111111")).thenReturn(VerifyResult.INVALID);

        assertThatThrownBy(() -> authService.verifyEmail("couple@example.com", "111111"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid or expired code")
                .satisfies(ex -> assertThat(((BadRequestException) ex).getCode()).isEqualTo("VERIFICATION_CODE_INVALID"));
    }

    @Test
    void lockedCodeReturns400TooManyAttempts() {
        unverifiedActiveUser();
        when(emailVerificationService.verify(1L, "111111")).thenReturn(VerifyResult.LOCKED);

        assertThatThrownBy(() -> authService.verifyEmail("couple@example.com", "111111"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Too many attempts. Request a new code.")
                .satisfies(ex -> assertThat(((BadRequestException) ex).getCode()).isEqualTo("VERIFICATION_CODE_LOCKED"));
    }

    @Test
    void unknownEmailGetsTheSameAnswerAsAWrongCode() {
        when(userService.findAccountByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verifyEmail("nobody@example.com", "042913"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EmailVerificationService.INVALID_CODE)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getCode()).isEqualTo("VERIFICATION_CODE_INVALID"));
        verifyNoInteractions(emailVerificationService);
    }

    @Test
    void verifyForDisabledAccountReturns400() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(false)));

        assertThatThrownBy(() -> authService.verifyEmail("couple@example.com", "042913"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EmailVerificationService.INVALID_CODE)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getCode()).isEqualTo("VERIFICATION_CODE_INVALID"));
        verifyNoInteractions(emailVerificationService);
    }

    @Test
    void alreadyVerifiedIsFineAndChecksNoCode() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));

        authService.verifyEmail("couple@example.com", "000000");

        // No try counted, nothing marked
        verifyNoInteractions(emailVerificationService);
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void verifyEmailIsNotTransactional() throws Exception {
        // The trap: with @Transactional here, the 400 would roll back the counted try
        // (EmailVerificationServiceDbTest shows that on a real database)
        assertThat(AuthService.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(AuthService.class.getMethod("verifyEmail", String.class, String.class)
                .isAnnotationPresent(Transactional.class)).isFalse();
    }

    // ---- resend verification (SMW-89: public, by email) ----

    @Test
    @SuppressWarnings("unchecked")
    void resendSendsANewCodeToAnUnverifiedUser() {
        unverifiedActiveUser();
        when(emailVerificationService.secondsUntilResendAllowed(1L)).thenReturn(0L);
        when(emailVerificationService.createCode(1L)).thenReturn("042913");

        authService.resendVerification("couple@example.com");

        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq("couple@example.com"), eq("Your Start My Wedding verification code"),
                eq("verify-email"), model.capture());
        assertThat(model.getValue()).containsEntry("code", "042913");
    }

    @Test
    void resendWithinTheCooldownReturns429WithTheSecondsLeft() {
        unverifiedActiveUser();
        when(emailVerificationService.secondsUntilResendAllowed(1L)).thenReturn(42L);

        assertThatThrownBy(() -> authService.resendVerification("couple@example.com"))
                .isInstanceOfSatisfying(TooManyRequestsException.class, ex -> {
                    assertThat(ex.getRetryAfterSeconds()).isEqualTo(42);
                    assertThat(ex).hasMessage("Please wait 42 seconds before requesting a new code.");
                    assertThat(ex.getCode()).isEqualTo("RESEND_COOLDOWN");
                });
        verify(emailVerificationService, never()).createCode(anyLong());
        verifyNoInteractions(emailService);
    }

    @Test
    void resendWaitMessageSaysSecondForOne() {
        assertThat(AuthService.resendWaitMessage(1)).isEqualTo("Please wait 1 second before requesting a new code.");
    }

    @Test
    void resendForUnknownEmailSendsNothing() {
        when(userService.findAccountByEmail("nobody@example.com")).thenReturn(Optional.empty());

        authService.resendVerification("nobody@example.com");

        verifyNoInteractions(emailVerificationService, emailService);
    }

    @Test
    void resendForVerifiedUserSendsNothing() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(true));

        authService.resendVerification("couple@example.com");

        verifyNoInteractions(emailVerificationService, emailService);
    }

    @Test
    void resendForDisabledAccountSendsNothingQuietly() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(false)));

        authService.resendVerification("couple@example.com");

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
        UserResponse created = couple(1L);
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(created);
        when(emailVerificationService.createCode(1L)).thenReturn("042913");

        UserResponse result = authService.registerCouple(COUPLE_REQUEST);

        assertThat(result).isEqualTo(created);
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq("couple@example.com"), eq("Your Start My Wedding verification code"),
                eq("verify-email"), model.capture());
        // Exactly these three, so no link sneaks back in
        assertThat(model.getValue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "fullName", "Nimali & Kasun",
                "code", "042913",
                "expiresInMinutes", 10L));
    }

    @Test
    void registerNeverLogsTheCode() {
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(couple(1L));
        when(emailVerificationService.createCode(1L)).thenReturn("042913");
        // Also the failure path, which logs a warning
        doThrow(new IllegalStateException("SMTP down 042913")).when(emailService).send(anyString(), anyString(),
                anyString(), any());

        Logger logger = (Logger) LoggerFactory.getLogger(AuthService.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            authService.registerCouple(COUPLE_REQUEST);
        } finally {
            logger.detachAppender(logs);
        }

        assertThat(logs.list).isNotEmpty();
        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(message -> message.contains("042913"))
                // Ids only, never the couple's email, names or phone
                .noneMatch(message -> message.contains("couple@example.com"))
                .noneMatch(message -> message.contains("Nimali"))
                .noneMatch(message -> message.contains("4567"));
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
        UserResponse created = couple(1L);
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(created);
        when(emailVerificationService.createCode(1L)).thenThrow(new IllegalStateException("DB hiccup"));

        assertThat(authService.registerCouple(COUPLE_REQUEST)).isEqualTo(created);
        verifyNoInteractions(emailService);
    }

    @Test
    void registerStillSucceedsWhenTheEmailFails() {
        UserResponse created = couple(1L);
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(created);
        when(emailVerificationService.createCode(1L)).thenReturn("042913");
        doThrow(new IllegalStateException("SMTP down")).when(emailService).send(anyString(), anyString(),
                anyString(), any());

        assertThat(authService.registerCouple(COUPLE_REQUEST)).isEqualTo(created);
    }

    @Test
    void failedRegistrationSendsNothing() {
        when(userService.createCouple(any(), any(), any(), any(), any(), any()))
                .thenThrow(new DuplicateResourceException("Email already registered"));

        assertThatThrownBy(() -> authService.registerCouple(COUPLE_REQUEST))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessage("Email already registered");
        verifyNoInteractions(emailVerificationService, emailService);
    }

    // ---- register couple (SMW-94) ----

    private static final CoupleRegisterRequest COUPLE_REQUEST = new CoupleRegisterRequest("couple@example.com",
            "Password1", "Nimali", "Kasun", "077 123-4567", true);

    @Test
    void registerCoupleSavesNormalisedPhoneNamesAndTheTermsTime() {
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(couple(1L));
        Instant before = Instant.now();

        authService.registerCouple(COUPLE_REQUEST);

        ArgumentCaptor<Instant> acceptedAt = ArgumentCaptor.forClass(Instant.class);
        verify(userService).createCouple(eq("couple@example.com"), eq("Password1"), eq("Nimali"), eq("Kasun"),
                eq("+94771234567"), acceptedAt.capture());
        // Server time, taken during the call
        assertThat(acceptedAt.getValue()).isBetween(before, Instant.now());
        verify(userService, never()).createUser(any(), any(), any(), any(), any());
    }

    @Test
    void registerCoupleNormalisesEveryAcceptedPhoneFormat() {
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(couple(1L));

        for (String phone : new String[] { "+94 77 123 4567", "+94771234567", "0771234567", "771234567" }) {
            authService.registerCouple(new CoupleRegisterRequest("couple@example.com", "Password1",
                    "Nimali", "Kasun", phone, true));
        }

        verify(userService, times(4)).createCouple(any(), any(), any(), any(), eq("+94771234567"), any());
    }

    @Test
    void registerCoupleRefusesABadPhoneOrUnacceptedTermsEvenWithoutValidation() {
        CoupleRegisterRequest badPhone = new CoupleRegisterRequest("couple@example.com", "Password1",
                "Nimali", "Kasun", "94771234567", true);
        CoupleRegisterRequest noTerms = new CoupleRegisterRequest("couple@example.com", "Password1",
                "Nimali", "Kasun", "0771234567", false);

        assertThatThrownBy(() -> authService.registerCouple(badPhone)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> authService.registerCouple(noTerms)).isInstanceOf(BadRequestException.class);
        verify(userService, never()).createCouple(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(emailVerificationService, emailService);
    }

    @Test
    void registerCodeIsMadeOnlyAfterTheCoupleExists() {
        when(userService.createCouple(any(), any(), any(), any(), any(), any())).thenReturn(couple(1L));
        when(emailVerificationService.createCode(1L)).thenReturn("042913");

        authService.registerCouple(COUPLE_REQUEST);

        InOrder order = inOrder(userService, emailVerificationService, emailService);
        order.verify(userService).createCouple(any(), any(), any(), any(), any(), any());
        order.verify(emailVerificationService).createCode(1L);
        order.verify(emailService).send(eq("couple@example.com"), anyString(), eq("verify-email"), any());
    }

    @Test
    void theOldRegisterNoLongerCreatesCouples() {
        RegisterRequest request = new RegisterRequest("couple@example.com", "Password1", "Nimal Perera", null);

        assertThatThrownBy(() -> authService.register(request, Role.COUPLE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userService, never()).createUser(any(), any(), any(), any(), any());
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

    // ---- register: existing emails and vendor re-apply (SMW-90) ----

    private static final RegisterRequest VENDOR_REQUEST =
            new RegisterRequest("vendor@example.com", "NewPassword1", "Saman Studio", "+94771234567");

    @Test
    void vendorRegisterWithACoupleOrAdminEmailIs409() {
        for (Role role : new Role[] { Role.COUPLE, Role.ADMIN }) {
            when(userService.findAccountByEmail("vendor@example.com"))
                    .thenReturn(Optional.of(existing(role, true, null)));

            assertThatThrownBy(() -> authService.register(VENDOR_REQUEST, Role.VENDOR))
                    .isInstanceOf(DuplicateResourceException.class)
                    .hasMessage("Email already registered");
        }
        assertNothingChangedOrSent();
    }

    @Test
    void vendorRegisterWithAnApprovedVendorEmailIs409() {
        when(userService.findAccountByEmail("vendor@example.com"))
                .thenReturn(Optional.of(existing(Role.VENDOR, true, VendorAccountStatus.APPROVED)));

        assertThatThrownBy(() -> authService.register(VENDOR_REQUEST, Role.VENDOR))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessage("Email already registered")
                .satisfies(ex -> assertThat(((DuplicateResourceException) ex).getCode()).isNull());
        assertNothingChangedOrSent();
    }

    @Test
    void vendorRegisterUnderReviewIs409WithItsOwnMessage() {
        when(userService.findAccountByEmail("vendor@example.com"))
                .thenReturn(Optional.of(existing(Role.VENDOR, true, VendorAccountStatus.PENDING_REVIEW)));

        assertThatThrownBy(() -> authService.register(VENDOR_REQUEST, Role.VENDOR))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessage("Your application is already under review.")
                .satisfies(ex -> assertThat(((DuplicateResourceException) ex).getCode()).isEqualTo("VENDOR_APPLICATION_UNDER_REVIEW"));
        assertNothingChangedOrSent();
    }

    @Test
    void disabledVendorCantReapplyWhateverItsStatus() {
        for (VendorAccountStatus status : VendorAccountStatus.values()) {
            when(userService.findAccountByEmail("vendor@example.com"))
                    .thenReturn(Optional.of(existing(Role.VENDOR, false, status)));

            assertThatThrownBy(() -> authService.register(VENDOR_REQUEST, Role.VENDOR))
                    .as(status.name())
                    .isInstanceOf(DuplicateResourceException.class)
                    .hasMessage("Email already registered");
        }
        assertNothingChangedOrSent();
    }

    @Test
    void vendorWithoutAStatusCantReapply() {
        // Only possible with hand-written SQL; fail closed
        when(userService.findAccountByEmail("vendor@example.com"))
                .thenReturn(Optional.of(existing(Role.VENDOR, true, null)));

        assertThatThrownBy(() -> authService.register(VENDOR_REQUEST, Role.VENDOR))
                .hasMessage("Email already registered");
        assertNothingChangedOrSent();
    }

    @Test
    void vendorCanReapplyFromEachOpenStatus() {
        for (VendorAccountStatus status : new VendorAccountStatus[] { VendorAccountStatus.EMAIL_NOT_VERIFIED,
                VendorAccountStatus.APPLICATION_NOT_SUBMITTED, VendorAccountStatus.REJECTED }) {
            UserResponse restarted = registered(2L, "vendor@example.com", "Saman Studio", Role.VENDOR);
            when(userService.findAccountByEmail("vendor@example.com"))
                    .thenReturn(Optional.of(existing(Role.VENDOR, true, status)));
            when(userService.restartVendorRegistration(2L, "NewPassword1", "Saman Studio", "+94771234567"))
                    .thenReturn(restarted);
            when(emailVerificationService.createCode(2L)).thenReturn("042913");

            assertThat(authService.register(VENDOR_REQUEST, Role.VENDOR)).as(status.name()).isEqualTo(restarted);
        }

        verify(userService, never()).createUser(any(), any(), any(), any(), any());
        verify(userService, times(3))
                .restartVendorRegistration(2L, "NewPassword1", "Saman Studio", "+94771234567");
        verify(refreshTokenService, times(3)).revokeAllForUser(2L);
        // An old application token never survives a re-apply
        verify(vendorApplicationTokenService, times(3)).closeAll(2L);
        verify(emailService, times(3)).send(eq("vendor@example.com"),
                eq("Your Start My Wedding verification code"), eq("verify-email"), any());
        // Re-apply never logs anyone in
        verify(refreshTokenService, never()).create(anyLong());
    }

    @Test
    void reapplyChecksTheCooldownFirstAndChangesNothingOn429() {
        when(userService.findAccountByEmail("vendor@example.com"))
                .thenReturn(Optional.of(existing(Role.VENDOR, true, VendorAccountStatus.REJECTED)));
        when(emailVerificationService.secondsUntilResendAllowed(2L)).thenReturn(42L);

        assertThatThrownBy(() -> authService.register(VENDOR_REQUEST, Role.VENDOR))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessage("Please wait 42 seconds before requesting a new code.")
                .satisfies(ex -> assertThat(((TooManyRequestsException) ex).getRetryAfterSeconds()).isEqualTo(42))
                .satisfies(ex -> assertThat(((TooManyRequestsException) ex).getCode()).isEqualTo("VENDOR_REAPPLY_COOLDOWN"));
        assertNothingChangedOrSent();
    }

    @Test
    void coupleRegisterNeverReappliesAVendorAccount() {
        CoupleRegisterRequest request = new CoupleRegisterRequest("vendor@example.com", "Password1",
                "Nimali", "Kasun", "0771234567", true);
        when(userService.createCouple(any(), any(), any(), any(), any(), any()))
                .thenThrow(new DuplicateResourceException("Email already registered"));

        assertThatThrownBy(() -> authService.registerCouple(request))
                .hasMessage("Email already registered");
        verify(userService, never()).restartVendorRegistration(anyLong(), any(), any(), any());
    }

    private void assertNothingChangedOrSent() {
        verify(userService, never()).createUser(any(), any(), any(), any(), any());
        verify(userService, never()).restartVendorRegistration(anyLong(), any(), any(), any());
        verify(refreshTokenService, never()).revokeAllForUser(anyLong());
        verify(vendorApplicationTokenService, never()).closeAll(anyLong());
        verify(emailVerificationService, never()).createCode(anyLong());
        verifyNoInteractions(emailService);
    }

    private UserAccount existing(Role role, boolean active, VendorAccountStatus vendorStatus) {
        return new UserAccount(2L, "vendor@example.com", passwordHash, role, "Old Name", active, vendorStatus);
    }

    private static UserResponse profile(boolean emailVerified) {
        return new UserResponse(1L, "couple@example.com", Role.COUPLE, "Nimal Perera", null, "ACTIVE",
                emailVerified, Instant.parse("2026-12-03T10:00:00Z"), null);
    }

    private static UserResponse registered(Long id, String email, String fullName, Role role) {
        return new UserResponse(id, email, role, fullName, null, "ACTIVE", false,
                Instant.parse("2026-12-03T10:00:00Z"),
                role == Role.VENDOR ? VendorAccountStatus.EMAIL_NOT_VERIFIED : null);
    }

    private static UserResponse couple(Long id) {
        return new UserResponse(id, "couple@example.com", Role.COUPLE, "Nimali & Kasun", "+94771234567", "ACTIVE",
                false, Instant.parse("2026-12-20T10:00:00Z"), null, "Nimali", "Kasun");
    }

    private void unverifiedActiveUser() {
        when(userService.findAccountByEmail("couple@example.com")).thenReturn(Optional.of(account(true)));
        when(userService.getById(1L)).thenReturn(profile(false));
    }

    private UserAccount account(boolean active) {
        return new UserAccount(1L, "couple@example.com", passwordHash, Role.COUPLE, "Nimal Perera", active);
    }
}
