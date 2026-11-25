package com.startmywedding.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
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

    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserService userService;
    private final RefreshTokenService refreshTokenService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

    // Checked against for unknown emails, so they take as long as a wrong password.
    private final String dummyPasswordHash;

    public AuthService(UserService userService, RefreshTokenService refreshTokenService, JwtService jwtService,
            PasswordEncoder passwordEncoder) {
        this.userService = userService;
        this.refreshTokenService = refreshTokenService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public UserResponse register(RegisterRequest request, Role role) {
        // Admins are never created through registration.
        if (role == Role.ADMIN) {
            throw new IllegalArgumentException("Admins can't register");
        }
        return userService.createUser(request.email(), request.password(), request.fullName(), request.phone(), role);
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

    private long expiresInSeconds() {
        return jwtService.getAccessTokenExpiration().toSeconds();
    }

    // The controller puts refreshToken into the cookie, body goes into the JSON.
    public record LoginResult(LoginResponse body, String refreshToken) {
    }

    public record RefreshResult(AccessTokenResponse body, String refreshToken) {
    }
}
