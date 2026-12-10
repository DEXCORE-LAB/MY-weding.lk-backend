package com.startmywedding.modules.vendor.service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.hibernate.validator.HibernateValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

// TODO(SMW-91): delete with NotConnectedProofStorage in part 2
class NotConnectedProofStorageTest {

    private final ValidatorFactory factory = Validation.byProvider(HibernateValidator.class).configure()
            .defaultLocale(Locale.ENGLISH).buildValidatorFactory();
    private final NotConnectedProofStorage storage = new NotConnectedProofStorage(factory.getValidator());

    @AfterEach
    void tearDown() {
        factory.close();
    }

    @Test
    void storingAPdfIsOneFieldErrorOnProof() {
        MockMultipartFile pdf = new MockMultipartFile("proof", "proof.pdf", "application/pdf",
                "%PDF-1.7".getBytes(StandardCharsets.US_ASCII));

        assertThatThrownBy(() -> storage.storePrivate(pdf))
                .isInstanceOfSatisfying(ConstraintViolationException.class, ex -> {
                    assertThat(ex.getConstraintViolations()).singleElement().satisfies(v -> {
                        assertThat(v.getPropertyPath().toString()).isEqualTo("proof");
                        assertThat(v.getMessage())
                                .isEqualTo("Document upload isn't available yet – please add a social media link.");
                    });
                });
    }

    @Test
    void deleteIsANoOp() {
        assertThatCode(() -> storage.delete("private/documents/any.pdf")).doesNotThrowAnyException();
    }
}
