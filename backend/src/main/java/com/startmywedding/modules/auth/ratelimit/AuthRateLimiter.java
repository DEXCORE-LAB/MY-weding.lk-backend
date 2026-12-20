package com.startmywedding.modules.auth.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.startmywedding.common.exception.TooManyRequestsException;
import com.startmywedding.modules.auth.config.RateLimitProperties;
import com.startmywedding.modules.auth.config.RateLimitProperties.EndpointLimits;
import com.startmywedding.modules.auth.service.AuthErrorCodes;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import io.github.bucket4j.local.LocalBucketBuilder;

/**
 * Per-IP and per-email limits for the public auth endpoints (SMW-106). One token bucket per key,
 * kept in memory: fine for one app instance (more instances would need a shared store).
 * Call check() before any lookup, so known and unknown emails are treated the same.
 */
@Component
public class AuthRateLimiter {

    static final String MESSAGE = "Too many attempts. Please try again in %d seconds.";
    // Caps memory per rule if someone sprays many IPs or emails
    static final long MAX_KEYS_PER_RULE = 100_000;

    private static final Logger log = LoggerFactory.getLogger(AuthRateLimiter.class);
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    // Used when the connection has no address, so those requests still share one bucket
    private static final String UNKNOWN_IP = "unknown";

    private final boolean enabled;
    private final TimeMeter timeMeter;
    private final Map<AuthRateLimitedEndpoint, Rule> ipRules = new EnumMap<>(AuthRateLimitedEndpoint.class);
    private final Map<AuthRateLimitedEndpoint, Rule> emailRules = new EnumMap<>(AuthRateLimitedEndpoint.class);

    @Autowired
    public AuthRateLimiter(RateLimitProperties properties) {
        this(properties, TimeMeter.SYSTEM_MILLISECONDS);
    }

    // Tests pass a fake clock
    AuthRateLimiter(RateLimitProperties properties, TimeMeter timeMeter) {
        this.enabled = properties.enabled();
        this.timeMeter = timeMeter;
        for (AuthRateLimitedEndpoint endpoint : AuthRateLimitedEndpoint.values()) {
            EndpointLimits limits = endpoint.limits(properties);
            ipRules.put(endpoint, new Rule(endpoint.name() + "_IP", limits.ip()));
            if (limits.email() != null) {
                emailRules.put(endpoint, new Rule(endpoint.name() + "_EMAIL", limits.email()));
            }
        }
    }

    /**
     * Takes one request from the IP bucket, then from the email bucket (if the endpoint has one and
     * email isn't blank). Throws 429 RATE_LIMIT_EXCEEDED when either is empty; a refused request uses nothing.
     */
    public void check(AuthRateLimitedEndpoint endpoint, String clientIp, String email) {
        if (!enabled) {
            return;
        }
        String ip = (clientIp == null || clientIp.isBlank()) ? UNKNOWN_IP : clientIp.trim();
        take(endpoint, ipRules.get(endpoint), ip);

        Rule emailRule = emailRules.get(endpoint);
        if (emailRule != null && email != null && !email.isBlank()) {
            take(endpoint, emailRule, email.trim().toLowerCase(Locale.ROOT));
        }
    }

    private void take(AuthRateLimitedEndpoint endpoint, Rule rule, String value) {
        Bucket bucket = rule.buckets().get(sha256Hex(rule.name() + ":" + value), key -> newBucket(rule.spec()));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return;
        }
        long seconds = toSecondsRoundedUp(probe.getNanosToWaitForRefill());
        // Rule name and path only: never the IP or the email
        log.info("Rate limit {} hit on {}", rule.name(), endpoint.path());
        throw new TooManyRequestsException(String.format(MESSAGE, seconds), seconds,
                AuthErrorCodes.RATE_LIMIT_EXCEEDED);
    }

    private Bucket newBucket(RateLimitSpec spec) {
        LocalBucketBuilder builder = Bucket.builder().withCustomTimePrecision(timeMeter);
        for (RateLimitSpec.Window window : spec.windows()) {
            // Greedy refill: tokens come back one by one, e.g. 10/15m gives one every 90 s
            builder.addLimit(limit -> limit.capacity(window.capacity())
                    .refillGreedy(window.capacity(), window.period()));
        }
        return builder.build();
    }

    // At least 1, so Retry-After is never 0
    private static long toSecondsRoundedUp(long nanos) {
        return Math.max(1, (nanos + NANOS_PER_SECOND - 1) / NANOS_PER_SECOND);
    }

    // Keys are hashed so plain IPs and emails aren't kept in memory
    private static String sha256Hex(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    // An idle bucket is full again after its longest window, so it can be dropped then
    private record Rule(String name, RateLimitSpec spec, Cache<String, Bucket> buckets) {

        Rule(String name, RateLimitSpec spec) {
            this(name, spec, Caffeine.newBuilder()
                    .maximumSize(MAX_KEYS_PER_RULE)
                    .expireAfterAccess(spec.longestPeriod())
                    .build());
        }
    }
}
