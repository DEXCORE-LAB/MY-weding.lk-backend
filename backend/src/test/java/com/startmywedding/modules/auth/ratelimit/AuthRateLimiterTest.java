package com.startmywedding.modules.auth.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.startmywedding.common.exception.TooManyRequestsException;
import com.startmywedding.modules.auth.config.RateLimitProperties;
import com.startmywedding.modules.auth.config.RateLimitProperties.EndpointLimits;
import com.startmywedding.modules.auth.service.AuthErrorCodes;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.bucket4j.TimeMeter;

class AuthRateLimiterTest {

    private static final String IP_A = "203.0.113.7";
    private static final String IP_B = "198.51.100.23";
    private static final String EMAIL = "bride@example.com";

    private final FakeTime time = new FakeTime();

    // Fake clock: time only moves when the test says so
    static class FakeTime implements TimeMeter {
        private long nanos;

        @Override
        public long currentTimeNanos() {
            return nanos;
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }

        void advance(Duration duration) {
            nanos += duration.toNanos();
        }
    }

    // login: 2 per IP, 3 per email a minute; forgot-password and reset-password have their own values
    private static RateLimitProperties properties(boolean enabled) {
        EndpointLimits small = limits("2/1m", "3/1m");
        return new RateLimitProperties(enabled, small, small, small, small, small,
                limits("5/1m", "5/1m"), new EndpointLimits(RateLimitSpec.valueOf("2/1m"), null));
    }

    private static EndpointLimits limits(String ip, String email) {
        return new EndpointLimits(RateLimitSpec.valueOf(ip), RateLimitSpec.valueOf(email));
    }

    private AuthRateLimiter limiter() {
        return new AuthRateLimiter(properties(true), time);
    }

    private static TooManyRequestsException refused(AuthRateLimiter limiter, AuthRateLimitedEndpoint endpoint,
            String ip, String email) {
        Throwable thrown = catchThrowable(() -> limiter.check(endpoint, ip, email));
        assertThat(thrown).isInstanceOf(TooManyRequestsException.class);
        return (TooManyRequestsException) thrown;
    }

    @Test
    void allowsUpToTheIpLimitThenRefuses() {
        AuthRateLimiter limiter = limiter();

        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, "one@example.com");
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, "two@example.com");

        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, "three@example.com");
    }

    @Test
    void allowsUpToTheEmailLimitThenRefusesFromAnyIp() {
        AuthRateLimiter limiter = limiter();

        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.1", EMAIL);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.2", EMAIL);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.3", EMAIL);

        refused(limiter, AuthRateLimitedEndpoint.LOGIN, "10.0.0.4", EMAIL);
    }

    @Test
    void refusalCarriesMessageCodeAndRetryAfter() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        TooManyRequestsException ex = refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        // 2 per minute refill greedily: one token every 30 s
        assertThat(ex.getRetryAfterSeconds()).isEqualTo(30);
        assertThat(ex.getMessage()).isEqualTo("Too many attempts. Please try again in 30 seconds.");
        assertThat(ex.getCode()).isEqualTo(AuthErrorCodes.RATE_LIMIT_EXCEEDED);
    }

    @Test
    void retryAfterIsRoundedUp() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        time.advance(Duration.ofMillis(20_200));

        // 9.8 s left
        assertThat(refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null).getRetryAfterSeconds())
                .isEqualTo(10);
    }

    @Test
    void retryAfterIsNeverZero() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        time.advance(Duration.ofMillis(29_999));

        assertThat(refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null).getRetryAfterSeconds())
                .isEqualTo(1);
    }

    @Test
    void tokensComeBackOverTime() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        time.advance(Duration.ofSeconds(30));

        assertThatCode(() -> limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null)).doesNotThrowAnyException();
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        time.advance(Duration.ofMinutes(1));

        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);
    }

    @Test
    void everyWindowMustAllowTheRequest() {
        EndpointLimits twoWindows = limits("2/1m,3/1h", "100/1m");
        RateLimitProperties properties = new RateLimitProperties(true, twoWindows, twoWindows, twoWindows,
                twoWindows, twoWindows, twoWindows, twoWindows);
        AuthRateLimiter limiter = new AuthRateLimiter(properties, time);

        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        time.advance(Duration.ofMinutes(1));
        // The minute window is full again, the hour window has one left
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        TooManyRequestsException ex = refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        // Now the hour window decides: much longer than a minute
        assertThat(ex.getRetryAfterSeconds()).isGreaterThan(60);
    }

    @Test
    void emailIsTrimmedAndCaseInsensitive() {
        AuthRateLimiter limiter = limiter();

        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.1", " Bride@Example.COM ");
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.2", "BRIDE@example.com");
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.3", "bride@example.com");

        refused(limiter, AuthRateLimitedEndpoint.LOGIN, "10.0.0.4", "bride@EXAMPLE.com  ");
    }

    @Test
    void anotherIpHasItsOwnBucket() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, null);
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, null);

        assertThatCode(() -> limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_B, null)).doesNotThrowAnyException();
    }

    @Test
    void anotherEndpointHasItsOwnBuckets() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);

        assertThatCode(() -> limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, IP_A, EMAIL))
                .doesNotThrowAnyException();
        assertThatCode(() -> limiter.check(AuthRateLimitedEndpoint.REGISTER_COUPLE, IP_A, EMAIL))
                .doesNotThrowAnyException();
    }

    @Test
    void ipRefusalDoesNotUseTheEmailBudget() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, "other@example.com");
        limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, "other@example.com");
        // IP_A is empty now: these never reach the email bucket
        for (int i = 0; i < 5; i++) {
            refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
        }

        // EMAIL still has all 3 tries
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.1", EMAIL);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.2", EMAIL);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.3", EMAIL);
        refused(limiter, AuthRateLimitedEndpoint.LOGIN, "10.0.0.4", EMAIL);
    }

    @Test
    void nullOrBlankEmailSkipsTheEmailCheck() {
        AuthRateLimiter limiter = limiter();

        for (int i = 0; i < 2; i++) {
            limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0." + i, null);
            limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.1." + i, "  ");
        }
    }

    @Test
    void resetPasswordHasNoEmailLimit() {
        AuthRateLimiter limiter = limiter();

        // Same email from many IPs: only the IP limit applies
        for (int i = 0; i < 10; i++) {
            limiter.check(AuthRateLimitedEndpoint.RESET_PASSWORD, "10.0.0." + i, EMAIL);
        }
        limiter.check(AuthRateLimitedEndpoint.RESET_PASSWORD, IP_A, null);
        limiter.check(AuthRateLimitedEndpoint.RESET_PASSWORD, IP_A, null);
        refused(limiter, AuthRateLimitedEndpoint.RESET_PASSWORD, IP_A, null);
    }

    @Test
    void eachEndpointUsesItsOwnSettings() {
        AuthRateLimiter limiter = limiter();

        // forgot-password allows 5 per IP, login only 2
        for (int i = 0; i < 5; i++) {
            limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, IP_A, null);
        }
        refused(limiter, AuthRateLimitedEndpoint.FORGOT_PASSWORD, IP_A, null);
    }

    @Test
    void missingIpStillSharesOneBucket() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.LOGIN, null, null);
        limiter.check(AuthRateLimitedEndpoint.LOGIN, " ", null);

        refused(limiter, AuthRateLimitedEndpoint.LOGIN, null, null);
    }

    @Test
    void disabledNeverRefuses() {
        AuthRateLimiter limiter = new AuthRateLimiter(properties(false), time);

        for (int i = 0; i < 50; i++) {
            limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
        }
    }

    @Test
    void sameAnswerWhetherOrNotTheEmailIsRegistered() {
        // The limiter never looks users up: an unknown email gets exactly the same refusal
        AuthRateLimiter limiter = limiter();
        for (String email : new String[] { EMAIL, "nobody-here@example.com" }) {
            limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, "10.0.0.1", email);
            limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, "10.0.0.2", email);
            limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, "10.0.0.3", email);
            limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, "10.0.0.4", email);
            limiter.check(AuthRateLimitedEndpoint.FORGOT_PASSWORD, "10.0.0.5", email);
            TooManyRequestsException ex = refused(limiter, AuthRateLimitedEndpoint.FORGOT_PASSWORD, "10.0.0.6",
                    email);
            assertThat(ex.getMessage()).isEqualTo("Too many attempts. Please try again in 12 seconds.");
        }
    }

    @Test
    void logsOnlyTheRuleAndPathNeverTheIpOrEmail() {
        Logger logger = (Logger) LoggerFactory.getLogger(AuthRateLimiter.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        Level oldLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logs.start();
        logger.addAppender(logs);
        try {
            AuthRateLimiter limiter = limiter();
            limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
            limiter.check(AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
            refused(limiter, AuthRateLimitedEndpoint.LOGIN, IP_A, EMAIL);
            limiter.check(AuthRateLimitedEndpoint.LOGIN, "10.0.0.1", EMAIL);
            refused(limiter, AuthRateLimitedEndpoint.LOGIN, "10.0.0.2", EMAIL);
        } finally {
            logger.detachAppender(logs);
            logger.setLevel(oldLevel);
        }

        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                "Rate limit LOGIN_IP hit on /api/v1/auth/login",
                "Rate limit LOGIN_EMAIL hit on /api/v1/auth/login");
        assertThat(logs.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(IP_A, "10.0.0.2", EMAIL, "bride");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void refusalIsATooManyRequestsException() {
        AuthRateLimiter limiter = limiter();
        limiter.check(AuthRateLimitedEndpoint.VERIFY_EMAIL, IP_A, EMAIL);
        limiter.check(AuthRateLimitedEndpoint.VERIFY_EMAIL, IP_A, EMAIL);

        assertThatThrownBy(() -> limiter.check(AuthRateLimitedEndpoint.VERIFY_EMAIL, IP_A, EMAIL))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageStartingWith("Too many attempts. Please try again in ");
    }
}
