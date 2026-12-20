package com.startmywedding.modules.auth.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// Couple sign-up rules with real Bean Validation (Hibernate Validator), no Spring
class CoupleRegisterRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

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
    void validRequestHasNoErrors() {
        assertThat(validator.validate(valid())).isEmpty();
    }

    @Test
    void namesAreTrimmed() {
        CoupleRegisterRequest request = new CoupleRegisterRequest("couple@example.com", "Password1",
                "  Nimali\t", " Kasun  ", "0771234567", true);

        assertThat(request.brideName()).isEqualTo("Nimali");
        assertThat(request.groomName()).isEqualTo("Kasun");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "   ", "\t" })
    void missingOrBlankNamesGetOneErrorEach(String name) {
        CoupleRegisterRequest request = new CoupleRegisterRequest("couple@example.com", "Password1",
                name, name, "0771234567", true);

        assertThat(errors(request)).containsExactlyInAnyOrder(
                "brideName: must not be blank",
                "groomName: must not be blank");
    }

    @Test
    void sixtyCharactersIsTheLimit() {
        String sixty = "A".repeat(60);
        // Spaces around don't count, they're trimmed first
        CoupleRegisterRequest ok = new CoupleRegisterRequest("couple@example.com", "Password1",
                "  " + sixty + "  ", sixty, "0771234567", true);
        CoupleRegisterRequest tooLong = new CoupleRegisterRequest("couple@example.com", "Password1",
                sixty + "B", sixty + "B", "0771234567", true);

        assertThat(validator.validate(ok)).isEmpty();
        assertThat(errors(tooLong)).containsExactlyInAnyOrder(
                "brideName: size must be between 0 and 60",
                "groomName: size must be between 0 and 60");
    }

    @ParameterizedTest
    @ValueSource(strings = { "+94 77 123 4567", "+94771234567", "0771234567", "771234567", "077-123-4567" })
    void acceptedPhoneFormats(String phone) {
        assertThat(validator.validate(withPhone(phone))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "94771234567", "0112345678", "077123456", "+447712345678", "077abc4567" })
    void badPhoneGetsTheSriLankaMessage(String phone) {
        assertThat(errors(withPhone(phone)))
                .containsExactly("phone: must be a Sri Lankan mobile number, e.g. +94 77 123 4567");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "  " })
    void missingPhoneGetsOneError(String phone) {
        assertThat(errors(withPhone(phone))).containsExactly("phone: must not be blank");
    }

    @Test
    void termsNotAcceptedIsAnError() {
        assertThat(errors(withTerms(false))).containsExactly("acceptedTerms: must be accepted");
    }

    @Test
    void missingTermsIsTheSameError() {
        assertThat(errors(withTerms(null))).containsExactly("acceptedTerms: must be accepted");
    }

    @Test
    void emailAndPasswordRulesAreTheSameAsBefore() {
        CoupleRegisterRequest request = new CoupleRegisterRequest("not-an-email", "abcdefgh",
                "Nimali", "Kasun", "0771234567", true);

        assertThat(errors(request)).containsExactlyInAnyOrder(
                "email: must be a well-formed email address",
                "password: must contain at least one letter and one number");
    }

    @Test
    void passwordOver72BytesIsRejected() {
        // 30 characters but 86 bytes (each Sinhala letter is 3 bytes)
        CoupleRegisterRequest request = new CoupleRegisterRequest("couple@example.com", "a1" + "ශ".repeat(28),
                "Nimali", "Kasun", "0771234567", true);

        assertThat(errors(request)).containsExactly("password: must be at most 72 bytes");
    }

    private static CoupleRegisterRequest valid() {
        return new CoupleRegisterRequest("couple@example.com", "Password1", "Nimali", "Kasun",
                "+94 77 123 4567", true);
    }

    private static CoupleRegisterRequest withPhone(String phone) {
        return new CoupleRegisterRequest("couple@example.com", "Password1", "Nimali", "Kasun", phone, true);
    }

    private static CoupleRegisterRequest withTerms(Boolean acceptedTerms) {
        return new CoupleRegisterRequest("couple@example.com", "Password1", "Nimali", "Kasun",
                "0771234567", acceptedTerms);
    }

    // "field: message" for each error, easy to compare
    private static List<String> errors(CoupleRegisterRequest request) {
        return validator.validate(request).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .toList();
    }
}
