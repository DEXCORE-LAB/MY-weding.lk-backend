package com.startmywedding.modules.auth.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import com.startmywedding.modules.auth.config.RateLimitProperties;
import com.startmywedding.modules.auth.ratelimit.RateLimitSpec.Window;

class RateLimitSpecTest {

    @Test
    void parsesOneWindow() {
        RateLimitSpec spec = RateLimitSpec.valueOf("10/15m");

        assertThat(spec.windows()).containsExactly(new Window(10, Duration.ofMinutes(15)));
    }

    @Test
    void parsesSeveralWindowsInOrder() {
        RateLimitSpec spec = RateLimitSpec.valueOf("5/1h,10/24h");

        assertThat(spec.windows()).containsExactly(
                new Window(5, Duration.ofHours(1)),
                new Window(10, Duration.ofHours(24)));
    }

    @Test
    void readsEveryUnit() {
        assertThat(RateLimitSpec.valueOf("1/30s").windows().get(0).period()).isEqualTo(Duration.ofSeconds(30));
        assertThat(RateLimitSpec.valueOf("1/2m").windows().get(0).period()).isEqualTo(Duration.ofMinutes(2));
        assertThat(RateLimitSpec.valueOf("1/3h").windows().get(0).period()).isEqualTo(Duration.ofHours(3));
        assertThat(RateLimitSpec.valueOf("1/1d").windows().get(0).period()).isEqualTo(Duration.ofDays(1));
    }

    @Test
    void allowsSpacesAroundEachWindow() {
        RateLimitSpec spec = RateLimitSpec.valueOf(" 5/1h , 10/24h ");

        assertThat(spec.windows()).hasSize(2);
    }

    @Test
    void longestPeriodIsTheBiggestWindow() {
        assertThat(RateLimitSpec.valueOf("10/24h,5/1h").longestPeriod()).isEqualTo(Duration.ofHours(24));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { " ", "10", "10/", "/15m", "10/15", "10/15x", "10/15M", "0/15m", "10/0m", "-1/15m",
            "10/-15m", "ten/15m", "10/15m,", ",10/15m", "10/15m,,5/1h", "10 /15m", "10/15 m", "1.5/15m",
            "10/15min", "9999999999/1m" })
    void rejectsBadText(String text) {
        assertThatThrownBy(() -> RateLimitSpec.valueOf(text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid rate limit")
                .hasMessageContaining("10/15m");
    }

    @Test
    void windowListCannotBeChangedAfterParsing() {
        RateLimitSpec spec = RateLimitSpec.valueOf("10/15m");

        assertThatThrownBy(() -> spec.windows().add(new Window(1, Duration.ofSeconds(1))))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // The settings in application.properties must bind, so the app can start with them
    @Test
    void realApplicationPropertiesBind() throws IOException {
        Properties file = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        RateLimitProperties properties = new Binder(new MapConfigurationPropertySource(file))
                .bind("app.rate-limit", RateLimitProperties.class).get();

        assertThat(properties.enabled()).isTrue();
        assertThat(properties.login().ip()).isEqualTo(RateLimitSpec.valueOf("30/15m"));
        assertThat(properties.login().email()).isEqualTo(RateLimitSpec.valueOf("10/15m"));
        assertThat(properties.resendVerification().email()).isEqualTo(RateLimitSpec.valueOf("5/1h,10/24h"));
        assertThat(properties.resetPassword().ip()).isEqualTo(RateLimitSpec.valueOf("10/1h"));
        assertThat(properties.resetPassword().email()).isNull();
    }

    @Test
    void missingSettingStopsBinding() {
        Map<String, String> settings = Map.of(
                "app.rate-limit.enabled", "true",
                "app.rate-limit.login.ip", "30/15m");

        assertThatThrownBy(() -> bind(settings))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessage("Missing setting app.rate-limit.login.email");
    }

    @Test
    void badValueStopsBinding() {
        Map<String, String> settings = Map.of("app.rate-limit.login.ip", "30 per 15 minutes");

        assertThatThrownBy(() -> bind(settings))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("Invalid rate limit '30 per 15 minutes'");
    }

    private static RateLimitProperties bind(Map<String, String> settings) {
        return new Binder(new MapConfigurationPropertySource(settings))
                .bindOrCreate("app.rate-limit", RateLimitProperties.class);
    }
}
