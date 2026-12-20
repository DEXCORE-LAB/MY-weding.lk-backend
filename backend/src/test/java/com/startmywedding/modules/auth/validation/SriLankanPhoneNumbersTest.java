package com.startmywedding.modules.auth.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// Normalising Sri Lankan mobile numbers, plus the @SriLankanPhone annotation with real Bean Validation
class SriLankanPhoneNumbersTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    record Sample(@SriLankanPhone String phone) {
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

    @ParameterizedTest
    @ValueSource(strings = {
            "+94 77 123 4567",
            "+94771234567",
            "0771234567",
            "771234567",
            "077-123-4567",
            "+94-77-123-4567",
            "077 123-4567",
            "  0771234567  "
    })
    void acceptedFormatsAllBecomeTheSameNumber(String raw) {
        assertThat(SriLankanPhoneNumbers.normalise(raw)).contains("+94771234567");
    }

    @Test
    void keepsTheRealDigits() {
        assertThat(SriLankanPhoneNumbers.normalise("070 987 6543")).contains("+94709876543");
        assertThat(SriLankanPhoneNumbers.normalise("+94 78 000 0001")).contains("+94780000001");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "",
            "   ",
            // country code without +
            "94771234567",
            // 0 after +94
            "+940771234567",
            // landlines aren't accepted (mobile only)
            "0112345678",
            "112345678",
            // too short / too long
            "077123456",
            "07712345678",
            "+9477123456",
            // other countries
            "+447712345678",
            "+91771234567",
            // letters, dots, brackets
            "077abc4567",
            "077.123.4567",
            "(077) 1234567",
            // + in the wrong place
            "94+771234567"
    })
    void rejectedFormats(String raw) {
        assertThat(SriLankanPhoneNumbers.normalise(raw)).isEmpty();
        assertThat(SriLankanPhoneNumbers.isValid(raw)).isFalse();
    }

    @Test
    void annotationAcceptsAValidNumber() {
        assertThat(validator.validate(new Sample("+94 77 123 4567"))).isEmpty();
    }

    @Test
    void annotationRejectsAnInvalidNumberWithOneMessage() {
        Set<ConstraintViolation<Sample>> violations = validator.validate(new Sample("94771234567"));

        assertThat(violations).hasSize(1);
        ConstraintViolation<Sample> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath()).hasToString("phone");
        assertThat(violation.getMessage()).isEqualTo("must be a Sri Lankan mobile number, e.g. +94 77 123 4567");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "   " })
    void annotationLeavesMissingValuesToNotBlank(String raw) {
        assertThat(validator.validate(new Sample(raw))).isEmpty();
    }
}
