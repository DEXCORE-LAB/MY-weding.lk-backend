package com.startmywedding.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

/**
 * Real Bean Validation (Hibernate Validator), no Spring.
 */
class MaxUtf8BytesValidatorTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    record Sample(@MaxUtf8Bytes(72) String password) {
    }

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void nullIsValid() {
        assertThat(validate(null)).isEmpty();
    }

    @Test
    void asciiUpTo72BytesIsValid() {
        assertThat(validate("a".repeat(72))).isEmpty();
    }

    @Test
    void ascii73BytesIsInvalid() {
        assertThat(validate("a".repeat(73))).hasSize(1);
    }

    @Test
    void countsBytesNotCharacters() {
        // "ශ" (Sinhala) is 3 bytes: 24 of them = 72 bytes, 25 = 75 bytes
        assertThat("ශ".getBytes(StandardCharsets.UTF_8)).hasSize(3);
        assertThat(validate("ශ".repeat(24))).isEmpty();
        assertThat(validate("ශ".repeat(25))).hasSize(1);
    }

    @Test
    void emojiCountAsFourBytes() {
        // 18 emoji = 72 bytes but only 36 Java chars, so @Size(max = 72) alone would let 19 through
        assertThat(validate("😀".repeat(18))).isEmpty();
        assertThat(validate("😀".repeat(19))).hasSize(1);
    }

    @Test
    void messageShowsTheLimit() {
        Set<ConstraintViolation<Sample>> violations = validate("a".repeat(73));
        assertThat(violations.iterator().next().getMessage()).isEqualTo("must be at most 72 bytes");
    }

    private static Set<ConstraintViolation<Sample>> validate(String password) {
        return validator.validate(new Sample(password));
    }
}
