package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.startmywedding.common.email.EmailService;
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
    private final EmailService emailService = mock(EmailService.class);
    private final AuthProperties authProperties = new AuthProperties(Duration.ofDays(7), false, Duration.ofMinutes(30));
    private final AuthService authService = new AuthService(userService, refreshTokenService, passwordResetService,
            emailService, jwtService, passwordEncoder, authProperties, "http://localhost:5173");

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

    // ---- register ----

    @Test
    void registerPassesTheRoleFromTheEndpoint() {
        RegisterRequest request = new RegisterRequest("vendor@example.com", "Password1", "Saman Studio", null);

        authService.register(request, Role.VENDOR);

        verify(userService).createUser(eq("vendor@example.com"), eq("Password1"), eq("Saman Studio"), any(),
                eq(Role.VENDOR));
    }

    @Test
    void adminsCantRegister() {
        RegisterRequest request = new RegisterRequest("admin@example.com", "Password1", "Admin", null);

        assertThatThrownBy(() -> authService.register(request, Role.ADMIN))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userService, never()).createUser(any(), any(), any(), any(), any());
    }

    private UserAccount account(boolean active) {
        return new UserAccount(1L, "couple@example.com", passwordHash, Role.COUPLE, "Nimal Perera", active);
    }
}
