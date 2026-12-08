package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;
import com.startmywedding.modules.auth.service.EmailVerificationService.VerifyResult;
import com.startmywedding.modules.user.service.UserService;

/**
 * Creating and checking verification codes (and the old SMW-51 links until Step 4).
 * Mocked repository, fixed clock, no database. EmailVerificationServiceDbTest uses a real one.
 */
class EmailVerificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    // Test-only key, never use it outside tests
    static final String TEST_CODE_SECRET = "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==";
    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false,
            Duration.ofMinutes(30), Duration.ofMinutes(10), 5, Duration.ofSeconds(60), TEST_CODE_SECRET);
    private static final Long USER_ID = 1L;

    private final EmailVerificationTokenRepository repository = mock(EmailVerificationTokenRepository.class);
    private final UserService userService = mock(UserService.class);
    private final EmailVerificationService service = new EmailVerificationService(repository, PROPERTIES,
            userService, Clock.fixed(NOW, ZoneOffset.UTC));
    // Same secret as the service, so tests can build the hash the service expects
    private final VerificationCodeHasher hasher = new VerificationCodeHasher(TEST_CODE_SECRET);

    // ---- createCode ----

    @Test
    void createCodeStoresOnlyTheHashWith10MinutesExpiry() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        String code = service.createCode(USER_ID);

        ArgumentCaptor<EmailVerificationToken> saved = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(repository).save(saved.capture());
        assertThat(code).matches("[0-9]{6}");
        assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getValue().getCodeHash()).isEqualTo(hasher.hash(USER_ID, code)).doesNotContain(code);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(saved.getValue().getAttempts()).isZero();
        assertThat(saved.getValue().isUsed()).isFalse();
    }

    @Test
    void createCodeClosesTheUsersOlderCodesFirst() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        service.createCode(USER_ID);

        // The other way round would close the new code too
        InOrder order = inOrder(repository);
        order.verify(repository).markAllUnusedAsUsed(USER_ID, NOW);
        order.verify(repository).save(any());
    }

    // ---- verify ----

    @Test
    void rightCodeVerifiesTheUser() {
        EmailVerificationToken code = openCode("042913", 0, NOW.plus(Duration.ofMinutes(10)));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(1);
        when(repository.markUsed(code.getId(), NOW)).thenReturn(1);

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.VERIFIED);

        // The try is counted before the compare, even for the right code
        InOrder order = inOrder(repository, userService);
        order.verify(repository).recordAttempt(code.getId(), 5, NOW);
        order.verify(repository).markUsed(code.getId(), NOW);
        order.verify(userService).markEmailVerified(USER_ID);
    }

    @Test
    void rightCodeOnTheLastAllowedTryStillWorks() {
        EmailVerificationToken code = openCode("042913", 4, NOW.plus(Duration.ofMinutes(10)));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(1);
        when(repository.markUsed(code.getId(), NOW)).thenReturn(1);

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.VERIFIED);
    }

    @Test
    void wrongCodeIsCountedAndInvalid() {
        EmailVerificationToken code = openCode("042913", 0, NOW.plus(Duration.ofMinutes(10)));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(1);

        assertThat(service.verify(USER_ID, "111111")).isEqualTo(VerifyResult.INVALID);

        verify(repository).recordAttempt(code.getId(), 5, NOW);
        verify(repository, never()).markUsed(anyLong(), any());
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void fifthWrongTryAlreadyAnswersLocked() {
        // 4 wrong tries before this one
        EmailVerificationToken code = openCode("042913", 4, NOW.plus(Duration.ofMinutes(10)));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(1);

        assertThat(service.verify(USER_ID, "111111")).isEqualTo(VerifyResult.LOCKED);
    }

    @Test
    void lockedCodeRejectsEvenTheRightCodeWithoutCountingAgain() {
        openCode("042913", 5, NOW.plus(Duration.ofMinutes(10)));

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.LOCKED);

        verify(repository, never()).recordAttempt(anyLong(), anyInt(), any());
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void expiredCodeIsInvalidAndNotCounted() {
        // Made exactly 10 minutes ago: expired at this very moment
        openCode("042913", 0, NOW);

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.INVALID);

        verify(repository, never()).recordAttempt(anyLong(), anyInt(), any());
    }

    @Test
    void codeStillWorksJustBeforeExpiry() {
        EmailVerificationToken code = openCode("042913", 0, NOW.plusSeconds(1));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(1);
        when(repository.markUsed(code.getId(), NOW)).thenReturn(1);

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.VERIFIED);
    }

    @Test
    void noOpenCodeIsInvalid() {
        when(repository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(USER_ID)).thenReturn(Optional.empty());

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.INVALID);

        verify(repository, never()).recordAttempt(anyLong(), anyInt(), any());
    }

    @Test
    void codeLockedByAParallelRequestIsLocked() {
        EmailVerificationToken code = openCode("042913", 4, NOW.plus(Duration.ofMinutes(10)));
        // Another guess took the last try between our read and our update
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(0);
        EmailVerificationToken nowLocked = copy(code);
        nowLocked.setAttempts(5);
        when(repository.findById(code.getId())).thenReturn(Optional.of(nowLocked));

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.LOCKED);
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void codeUsedByAParallelRequestIsInvalid() {
        EmailVerificationToken code = openCode("042913", 0, NOW.plus(Duration.ofMinutes(10)));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(0);
        EmailVerificationToken nowUsed = copy(code);
        nowUsed.setUsedAt(NOW);
        when(repository.findById(code.getId())).thenReturn(Optional.of(nowUsed));

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.INVALID);
    }

    @Test
    void rightCodeThatLostTheRaceIsInvalid() {
        EmailVerificationToken code = openCode("042913", 0, NOW.plus(Duration.ofMinutes(10)));
        when(repository.recordAttempt(code.getId(), 5, NOW)).thenReturn(1);
        // The same code was sent twice at once and the other request used it first
        when(repository.markUsed(code.getId(), NOW)).thenReturn(0);

        assertThat(service.verify(USER_ID, "042913")).isEqualTo(VerifyResult.INVALID);
        verify(userService, never()).markEmailVerified(anyLong());
    }

    // ---- secondsUntilResendAllowed ----

    @Test
    void resendIsAllowedWhenTheUserHasNoCode() {
        when(repository.findFirstByUserIdOrderByIdDesc(USER_ID)).thenReturn(Optional.empty());

        assertThat(service.secondsUntilResendAllowed(USER_ID)).isZero();
    }

    @Test
    void resendWaitIsCountedFromTheNewestCode() {
        newestCodeCreatedAt(NOW.minusSeconds(20));

        assertThat(service.secondsUntilResendAllowed(USER_ID)).isEqualTo(40);
    }

    @Test
    void resendWaitIsRoundedUp() {
        newestCodeCreatedAt(NOW.minusMillis(59_500));

        assertThat(service.secondsUntilResendAllowed(USER_ID)).isEqualTo(1);
    }

    @Test
    void resendIsAllowedExactlyAfterTheCooldown() {
        newestCodeCreatedAt(NOW.minusSeconds(60));
        assertThat(service.secondsUntilResendAllowed(USER_ID)).isZero();

        newestCodeCreatedAt(NOW.minusSeconds(3_600));
        assertThat(service.secondsUntilResendAllowed(USER_ID)).isZero();
    }

    // ---- Old SMW-51 link methods (removed in Step 4) ----

    @Test
    void storesOnlyTheHashWithTheConfiguredExpiry() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        String raw = service.createToken(1L);

        ArgumentCaptor<EmailVerificationToken> saved = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(repository).save(saved.capture());
        assertThat(raw).hasSize(43);
        assertThat(saved.getValue().getUserId()).isEqualTo(1L);
        assertThat(saved.getValue().getCodeHash()).isEqualTo(TokenGenerator.sha256Hex(raw)).isNotEqualTo(raw);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(saved.getValue().isUsed()).isFalse();
    }

    @Test
    void closesTheUsersOlderLinksBeforeSavingTheNewOne() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        service.createToken(1L);

        // The other way round would close the new link too
        InOrder order = inOrder(repository);
        order.verify(repository).markAllUnusedAsUsed(1L, NOW);
        order.verify(repository).save(any());
    }

    @Test
    void everyTokenIsDifferent() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        assertThat(service.createToken(1L)).isNotEqualTo(service.createToken(1L));
    }

    // ---- consume ----

    @Test
    void validTokenReturnsUserIdAndIsUsedUp() {
        EmailVerificationToken token = stored("raw", NOW.plus(Duration.ofHours(24)), null);
        when(repository.markUsed(10L, NOW)).thenReturn(1);

        assertThat(service.consume("raw")).isEqualTo(1L);

        verify(repository).markUsed(10L, NOW);
        verify(repository).markAllUnusedAsUsed(token.getUserId(), NOW);
    }

    @Test
    void usedTokenIsRejected() {
        stored("raw", NOW.plus(Duration.ofHours(24)), NOW.minusSeconds(60));

        assertThatThrownBy(() -> service.consume("raw"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("This verification link is invalid or has expired");
        verify(repository, never()).markUsed(anyLong(), any());
    }

    @Test
    void tokenExpiresAfter24Hours() {
        // Made exactly 24 hours ago: expired at this very moment
        stored("raw", NOW, null);

        assertThatThrownBy(() -> service.consume("raw"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EmailVerificationService.INVALID_VERIFICATION_LINK);
    }

    @Test
    void tokenStillWorksJustBeforeExpiry() {
        stored("raw", NOW.plusSeconds(1), null);
        when(repository.markUsed(10L, NOW)).thenReturn(1);

        assertThat(service.consume("raw")).isEqualTo(1L);
    }

    @Test
    void unknownOrBlankTokenIsRejected() {
        when(repository.findByCodeHash(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consume("nope")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.consume(" ")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.consume(null)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void lostRaceIsRejected() {
        stored("raw", NOW.plus(Duration.ofHours(24)), null);
        // Another click used it between our read and our update
        when(repository.markUsed(10L, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.consume("raw")).isInstanceOf(BadRequestException.class);
        verify(repository, never()).markAllUnusedAsUsed(anyLong(), any());
    }

    // ---- findUserId ----

    @Test
    void findUserIdAnswersEvenForUsedOrExpiredLinks() {
        stored("raw", NOW.minusSeconds(60), NOW.minusSeconds(120));

        assertThat(service.findUserId("raw")).contains(1L);
    }

    @Test
    void findUserIdIsEmptyForUnknownOrBlankTokens() {
        when(repository.findByCodeHash(anyString())).thenReturn(Optional.empty());

        assertThat(service.findUserId("nope")).isEmpty();
        assertThat(service.findUserId("")).isEmpty();
        assertThat(service.findUserId(null)).isEmpty();
    }

    // The user's open code as the repository "has" it
    private EmailVerificationToken openCode(String code, int attempts, Instant expiresAt) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(20L);
        token.setUserId(USER_ID);
        token.setCodeHash(hasher.hash(USER_ID, code));
        token.setAttempts(attempts);
        token.setExpiresAt(expiresAt);
        token.setCreatedAt(expiresAt.minus(Duration.ofMinutes(10)));
        when(repository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(USER_ID)).thenReturn(Optional.of(token));
        return token;
    }

    private void newestCodeCreatedAt(Instant createdAt) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(20L);
        token.setUserId(USER_ID);
        token.setCreatedAt(createdAt);
        when(repository.findFirstByUserIdOrderByIdDesc(USER_ID)).thenReturn(Optional.of(token));
    }

    private static EmailVerificationToken copy(EmailVerificationToken original) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(original.getId());
        token.setUserId(original.getUserId());
        token.setCodeHash(original.getCodeHash());
        token.setAttempts(original.getAttempts());
        token.setExpiresAt(original.getExpiresAt());
        token.setUsedAt(original.getUsedAt());
        return token;
    }

    // A token the repository "has" for user 1, stored under the hash of raw
    private EmailVerificationToken stored(String raw, Instant expiresAt, Instant usedAt) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(10L);
        token.setUserId(1L);
        token.setCodeHash(TokenGenerator.sha256Hex(raw));
        token.setExpiresAt(expiresAt);
        token.setUsedAt(usedAt);
        when(repository.findByCodeHash(TokenGenerator.sha256Hex(raw))).thenReturn(Optional.of(token));
        return token;
    }
}
