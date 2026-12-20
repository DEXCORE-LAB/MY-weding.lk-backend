package com.startmywedding.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.TooManyRequestsException;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.dto.request.CoupleRegisterRequest;
import com.startmywedding.modules.auth.dto.request.LoginRequest;
import com.startmywedding.modules.auth.dto.request.RegisterRequest;
import com.startmywedding.modules.auth.dto.response.AccessTokenResponse;
import com.startmywedding.modules.auth.dto.response.LoginResponse;
import com.startmywedding.modules.auth.dto.response.VerifyEmailResponse;
import com.startmywedding.modules.auth.validation.SriLankanPhoneNumbers;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.service.UserService;

@Service
public class AuthService {

    // Same message for unknown email and wrong password, so nobody can test which emails exist.
    public static final String INVALID_CREDENTIALS = "Invalid email or password";
    public static final String ACCOUNT_DISABLED = "Account is disabled";
    public static final String APPLICATION_UNDER_REVIEW = "Your application is already under review.";
    public static final String EMAIL_NOT_VERIFIED = "Please verify your email before logging in.";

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
    private final VendorApplicationTokenService vendorApplicationTokenService;
    private final EmailService emailService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties properties;
    private final String frontendUrl;

    // Checked against for unknown emails, so they take as long as a wrong password.
    private final String dummyPasswordHash;

    public AuthService(UserService userService, RefreshTokenService refreshTokenService,
            PasswordResetService passwordResetService, EmailVerificationService emailVerificationService,
            VendorApplicationTokenService vendorApplicationTokenService,
            EmailService emailService, JwtService jwtService,
            PasswordEncoder passwordEncoder, AuthProperties properties,
            @Value("${app.frontend-url}") String frontendUrl) {
        this.userService = userService;
        this.refreshTokenService = refreshTokenService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.vendorApplicationTokenService = vendorApplicationTokenService;
        this.emailService = emailService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.frontendUrl = frontendUrl;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Couple sign-up (SMW-94). No @Transactional: createCouple has committed the user before the
     * verification code is made. Any existing email -> 409 from createCouple. Never logs anyone in.
     */
    public UserResponse registerCouple(CoupleRegisterRequest request) {
        // The request validation already checked both; this is only a second line of defence
        if (!Boolean.TRUE.equals(request.acceptedTerms())) {
            throw new BadRequestException("The terms must be accepted");
        }
        String phone = SriLankanPhoneNumbers.normalise(request.phone())
                .orElseThrow(() -> new BadRequestException("Invalid phone number"));

        UserResponse user = userService.createCouple(request.email(), request.password(), request.brideName(),
                request.groomName(), phone, Instant.now());
        sendVerificationEmail(user.id(), user.email(), user.fullName());
        return user;
    }

    /**
     * Vendor sign-up only (couples use registerCouple, admins never register).
     * No @Transactional: createUser has committed the user before the verification code is made.
     * A vendor email that isn't approved or under review can register again (re-apply, SMW-90).
     * Never logs anyone in.
     */
    public UserResponse register(RegisterRequest request, Role role) {
        if (role != Role.VENDOR) {
            throw new IllegalArgumentException("Only vendors register here");
        }
        Optional<UserAccount> existing = userService.findAccountByEmail(request.email());
        if (existing.isPresent()) {
            return reapplyAsVendor(existing.get(), request);
        }
        UserResponse user = userService.createUser(request.email(), request.password(), request.fullName(),
                request.phone(), role);
        sendVerificationEmail(user.id(), user.email(), user.fullName());
        return user;
    }

    // Same email registers as a vendor again: new password/name, new code, back to EMAIL_NOT_VERIFIED
    private UserResponse reapplyAsVendor(UserAccount account, RegisterRequest request) {
        VendorAccountStatus status = account.vendorStatus();
        if (status == VendorAccountStatus.PENDING_REVIEW && account.active()) {
            throw new DuplicateResourceException(APPLICATION_UNDER_REVIEW,
                    AuthErrorCodes.VENDOR_APPLICATION_UNDER_REVIEW);
        }
        boolean canReapply = status == VendorAccountStatus.EMAIL_NOT_VERIFIED
                || status == VendorAccountStatus.APPLICATION_NOT_SUBMITTED
                || status == VendorAccountStatus.REJECTED;
        // Couples, admins, approved or disabled accounts (and a vendor with no status)
        if (account.role() != Role.VENDOR || !account.active() || !canReapply) {
            throw new DuplicateResourceException(UserService.EMAIL_ALREADY_REGISTERED);
        }

        // Cooldown first, so a 429 changes nothing
        long secondsLeft = emailVerificationService.secondsUntilResendAllowed(account.id());
        if (secondsLeft > 0) {
            throw new TooManyRequestsException(resendWaitMessage(secondsLeft), secondsLeft,
                    AuthErrorCodes.VENDOR_REAPPLY_COOLDOWN);
        }

        UserResponse user = userService.restartVendorRegistration(account.id(), request.password(),
                request.fullName(), request.phone());
        // There shouldn't be any sessions or open tokens, but a re-apply must never leave one behind
        refreshTokenService.revokeAllForUser(user.id());
        vendorApplicationTokenService.closeAll(user.id());
        log.info("Vendor user {} registered again (was {})", user.id(), status);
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
        // Vendors log in only once approved (SMW-90); nothing is issued before this point
        Optional<VendorLoginBlock> block = vendorLoginBlock(user);
        if (block.isPresent()) {
            log.info("Login refused for vendor user {}: {}", user.id(), block.get());
            throw block.get().toException();
        }
        // Couples must enter the email code first (SMW-94); still after the password check
        if (isUnverifiedCouple(user)) {
            log.info("Login refused for unverified couple user {}", user.id());
            throw emailNotVerified();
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
        // A session can't outlive a rejection: same rule as login, and every refresh token goes
        Optional<VendorLoginBlock> block = vendorLoginBlock(user);
        if (block.isPresent()) {
            refreshTokenService.revokeAllForUser(userId);
            log.info("Refresh refused for vendor user {}: {}", userId, block.get());
            throw block.get().toException();
        }
        // An old session from before SMW-94 can't skip the email check either
        if (isUnverifiedCouple(user)) {
            refreshTokenService.revokeAllForUser(userId);
            log.info("Refresh refused for unverified couple user {}", userId);
            throw emailNotVerified();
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
     * Checks the 6-digit code for this email. Already verified → nothing to do (the caller answers 204).
     * Unknown email, disabled account, wrong/expired/missing code → 400 INVALID_CODE; locked → 400 TOO_MANY_ATTEMPTS.
     * NOT @Transactional on purpose: verify() commits the counted try first, and only then do we
     * throw the 400. Inside one transaction the 400 would roll the count back
     * (see EmailVerificationServiceDbTest and verifyEmailIsNotTransactional).
     * A vendor whose code was right gets the one-time application token (SMW-90); everyone else
     * gets empty (204). Already verified → empty too: no code was checked, so no token.
     */
    public Optional<VerifyEmailResponse> verifyEmail(String email, String code) {
        // Unknown email gets the same answer as a wrong code, so it can't be used to find accounts
        UserAccount user = userService.findAccountByEmail(email)
                .orElseThrow(AuthService::invalidCode);
        // Same rule as password reset: a disabled account can't change anything
        if (!user.active()) {
            throw invalidCode();
        }
        // Sent twice, or the user already verified: not an error
        if (userService.getById(user.id()).emailVerified()) {
            return Optional.empty();
        }

        switch (emailVerificationService.verify(user.id(), code)) {
            case VERIFIED -> log.info("Email verified for user {}", user.id());
            case LOCKED -> throw new BadRequestException(EmailVerificationService.TOO_MANY_ATTEMPTS,
                    AuthErrorCodes.VERIFICATION_CODE_LOCKED);
            case INVALID -> throw invalidCode();
        }
        if (user.role() != Role.VENDOR) {
            return Optional.empty();
        }
        // Own transaction, after the verify committed. If this fails, re-registering gives a new code.
        String applicationToken = vendorApplicationTokenService.createToken(user.id());
        log.info("Application token issued for vendor user {}", user.id());
        return Optional.of(new VerifyEmailResponse(applicationToken, vendorApplicationTokenService.expiresInSeconds()));
    }

    /**
     * Public: emails a new code (older ones stop working). Nobody is logged in yet at this point.
     * Unknown email, disabled account or already verified → nothing happens (the caller answers 204).
     * Within the cooldown → 429 with the seconds left.
     */
    public void resendVerification(String email) {
        Optional<UserAccount> account = userService.findAccountByEmail(email);
        if (account.isEmpty() || !account.get().active()) {
            return;
        }
        UserAccount user = account.get();
        if (userService.getById(user.id()).emailVerified()) {
            return;
        }
        long secondsLeft = emailVerificationService.secondsUntilResendAllowed(user.id());
        if (secondsLeft > 0) {
            throw new TooManyRequestsException(resendWaitMessage(secondsLeft), secondsLeft,
                    AuthErrorCodes.RESEND_COOLDOWN);
        }
        sendVerificationEmail(user.id(), user.email(), user.fullName());
    }

    // Same 400 for unknown email, disabled account and wrong/expired code
    private static BadRequestException invalidCode() {
        return new BadRequestException(EmailVerificationService.INVALID_CODE, AuthErrorCodes.VERIFICATION_CODE_INVALID);
    }

    // "Please wait 42 seconds before requesting a new code."
    static String resendWaitMessage(long seconds) {
        return "Please wait " + seconds + (seconds == 1 ? " second" : " seconds") + " before requesting a new code.";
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

    // Couples and admins are never blocked here
    private static Optional<VendorLoginBlock> vendorLoginBlock(UserAccount user) {
        if (user.role() != Role.VENDOR) {
            return Optional.empty();
        }
        return VendorLoginBlock.forStatus(user.vendorStatus());
    }

    // Only couples are checked; vendors have their own status and admins are seeded verified
    private boolean isUnverifiedCouple(UserAccount user) {
        return user.role() == Role.COUPLE && !userService.getById(user.id()).emailVerified();
    }

    private static ForbiddenException emailNotVerified() {
        return new ForbiddenException(EMAIL_NOT_VERIFIED, AuthErrorCodes.EMAIL_NOT_VERIFIED);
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
