package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.config.RateLimitProperties;
import com.startmywedding.modules.auth.config.RateLimitProperties.EndpointLimits;
import com.startmywedding.modules.auth.ratelimit.AuthRateLimiter;
import com.startmywedding.modules.auth.ratelimit.RateLimitSpec;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;
import com.startmywedding.modules.auth.repository.PasswordResetTokenRepository;
import com.startmywedding.modules.auth.repository.RefreshTokenRepository;
import com.startmywedding.modules.auth.repository.VendorApplicationTokenRepository;
import com.startmywedding.modules.user.service.UserService;

/**
 * Lets real Spring build the token services, like at app start. Unit tests use `new`, so they
 * can't see a bean that Spring can't create (SMW-50: two constructors, no @Autowired).
 */
class AuthServicesWiringTest {

    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false,
            Duration.ofMinutes(30), Duration.ofMinutes(10), 5,
            Duration.ofSeconds(60), "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==",
            Duration.ofMinutes(60));

    // SMW-106: the limiter also has a test-only TimeMeter constructor
    private static final EndpointLimits LIMITS = new EndpointLimits(RateLimitSpec.valueOf("10/1m"),
            RateLimitSpec.valueOf("5/1m"));
    private static final RateLimitProperties RATE_LIMITS = new RateLimitProperties(true, LIMITS, LIMITS, LIMITS,
            LIMITS, LIMITS, LIMITS, new EndpointLimits(RateLimitSpec.valueOf("10/1m"), null));

    @Test
    void springCanBuildTheTokenServices() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(AuthProperties.class, () -> PROPERTIES);
            context.registerBean(RefreshTokenRepository.class, () -> mock(RefreshTokenRepository.class));
            context.registerBean(PasswordResetTokenRepository.class, () -> mock(PasswordResetTokenRepository.class));
            context.registerBean(EmailVerificationTokenRepository.class,
                    () -> mock(EmailVerificationTokenRepository.class));
            // EmailVerificationService marks the user verified (SMW-89)
            context.registerBean(UserService.class, () -> mock(UserService.class));
            context.registerBean(VendorApplicationTokenRepository.class,
                    () -> mock(VendorApplicationTokenRepository.class));
            context.registerBean(RateLimitProperties.class, () -> RATE_LIMITS);
            context.register(RefreshTokenService.class, PasswordResetService.class, EmailVerificationService.class,
                    VendorApplicationTokenService.class, AuthRateLimiter.class);
            context.refresh();

            assertThat(context.getBean(RefreshTokenService.class)).isNotNull();
            assertThat(context.getBean(PasswordResetService.class)).isNotNull();
            assertThat(context.getBean(EmailVerificationService.class)).isNotNull();
            assertThat(context.getBean(VendorApplicationTokenService.class)).isNotNull();
            assertThat(context.getBean(AuthRateLimiter.class)).isNotNull();
        }
    }

    @Test
    void thisTestWouldCatchTwoConstructorsWithoutAutowired() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(AuthProperties.class, () -> PROPERTIES);
            context.register(TwoConstructorsNoAutowired.class);

            assertThatThrownBy(context::refresh).isInstanceOf(BeanCreationException.class);
        }
    }

    // The SMW-50 mistake on purpose: Spring can't choose, so startup fails
    static class TwoConstructorsNoAutowired {

        public TwoConstructorsNoAutowired(AuthProperties properties) {
        }

        TwoConstructorsNoAutowired(AuthProperties properties, Clock clock) {
        }
    }
}
