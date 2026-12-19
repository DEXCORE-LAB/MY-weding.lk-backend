package com.startmywedding.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// SMW-113: the RSVP token in the path must never reach the logs
class GlobalExceptionHandlerLogPathTest {

    @Test
    void rsvpTokenIsMasked() {
        assertThat(GlobalExceptionHandler.logPath("/api/v1/rsvp/AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde"))
                .isEqualTo("/api/v1/rsvp/***");
    }

    @Test
    void onlyTheTokenSegmentIsMasked() {
        assertThat(GlobalExceptionHandler.logPath("/api/v1/rsvp/secret/extra")).isEqualTo("/api/v1/rsvp/***/extra");
    }

    @Test
    void otherPathsAreUnchanged() {
        assertThat(GlobalExceptionHandler.logPath("/api/v1/couple/guests/12")).isEqualTo("/api/v1/couple/guests/12");
        assertThat(GlobalExceptionHandler.logPath("/api/v1/rsvp/")).isEqualTo("/api/v1/rsvp/");
        assertThat(GlobalExceptionHandler.logPath("/x/api/v1/rsvp/secret")).isEqualTo("/x/api/v1/rsvp/secret");
        assertThat(GlobalExceptionHandler.logPath(null)).isNull();
    }
}
