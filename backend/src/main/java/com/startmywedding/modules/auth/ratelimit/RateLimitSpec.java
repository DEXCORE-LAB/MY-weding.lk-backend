package com.startmywedding.modules.auth.ratelimit;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One rate limit setting, written like "10/15m" (10 requests per 15 minutes) or
 * "5/1h,10/24h" (both windows must allow the request). Units: s, m, h, d.
 */
public record RateLimitSpec(List<Window> windows) {

    private static final Pattern WINDOW = Pattern.compile("^(\\d{1,9})/(\\d{1,6})([smhd])$");

    // capacity requests per period
    public record Window(long capacity, Duration period) {
    }

    public RateLimitSpec {
        if (windows == null || windows.isEmpty()) {
            throw new IllegalArgumentException("A rate limit needs at least one window, e.g. 10/15m");
        }
        windows = List.copyOf(windows);
    }

    // Spring calls valueOf to turn the property text into a RateLimitSpec
    public static RateLimitSpec valueOf(String text) {
        if (text == null || text.isBlank()) {
            throw invalid(text);
        }
        List<Window> windows = new ArrayList<>();
        for (String part : text.split(",", -1)) {
            Matcher matcher = WINDOW.matcher(part.trim());
            if (!matcher.matches()) {
                throw invalid(text);
            }
            long capacity = Long.parseLong(matcher.group(1));
            long amount = Long.parseLong(matcher.group(2));
            if (capacity == 0 || amount == 0) {
                throw invalid(text);
            }
            windows.add(new Window(capacity, toDuration(amount, matcher.group(3))));
        }
        return new RateLimitSpec(windows);
    }

    // The longest window: how long an unused bucket must be kept
    public Duration longestPeriod() {
        return windows.stream().map(Window::period).max(Duration::compareTo).orElseThrow();
    }

    private static Duration toDuration(long amount, String unit) {
        return switch (unit) {
            case "s" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            default -> Duration.ofDays(amount);
        };
    }

    private static IllegalArgumentException invalid(String text) {
        return new IllegalArgumentException("Invalid rate limit '" + text
                + "': use requests/period like 10/15m, or several like 5/1h,10/24h (units s, m, h, d)");
    }
}
