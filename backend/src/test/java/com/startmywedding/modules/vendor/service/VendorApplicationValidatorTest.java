package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.hibernate.validator.HibernateValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.FileTooLargeException;
import com.startmywedding.common.exception.GlobalExceptionHandler;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

// Real Hibernate Validator, mocked repositories: no database, no Spring context.
class VendorApplicationValidatorTest {

    private static final Long USER_ID = 7L;

    private final VendorCategoryRepository categoryRepository = mock(VendorCategoryRepository.class);
    private final VendorRepository vendorRepository = mock(VendorRepository.class);
    private ValidatorFactory factory;
    private VendorApplicationValidator applicationValidator;

    @BeforeEach
    void setUp() {
        when(categoryRepository.findByCode(anyString())).thenReturn(Optional.empty());
        when(categoryRepository.findByCode("PHOTOGRAPHER")).thenReturn(Optional.of(category("PHOTOGRAPHER", true)));
        when(categoryRepository.findByCode("OLD_CATEGORY")).thenReturn(Optional.of(category("OLD_CATEGORY", false)));

        // Hands our validator the mocked repository, like Spring injects the real one
        // English messages on every machine
        var configuration = Validation.byProvider(HibernateValidator.class).configure().defaultLocale(Locale.ENGLISH);
        ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
        factory = configuration.constraintValidatorFactory(new ConstraintValidatorFactory() {
            @Override
            @SuppressWarnings("unchecked")
            public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
                if (key == ValidApplicationValidator.class) {
                    return (T) new ValidApplicationValidator(categoryRepository);
                }
                return defaults.getInstance(key);
            }

            @Override
            public void releaseInstance(ConstraintValidator<?, ?> instance) {
            }
        }).buildValidatorFactory();
        applicationValidator = new VendorApplicationValidator(factory.getValidator(), vendorRepository);
    }

    @AfterEach
    void tearDown() {
        factory.close();
    }

    // ---- Happy paths ----

    @Test
    void linkOnlyIsValid() {
        assertValid(request(), null);
    }

    @Test
    void pdfOnlyIsValid() {
        assertValid(withLink(request(), null), pdf());
    }

    @Test
    void pdfAndLinkIsValid() {
        assertValid(request(), pdf());
    }

    @Test
    void emptyLinkWithPdfIsValid() {
        assertValid(withLink(request(), ""), pdf());
    }

    @Test
    void emptyPartWithoutFileNameCountsAsNoFile() {
        // What a form sends when no file was chosen
        MockMultipartFile nothingChosen = new MockMultipartFile("proof", "", "application/octet-stream", new byte[0]);
        assertValid(request(), nothingChosen);
        assertErrors(withLink(request(), null), nothingChosen, "proof", ValidApplicationValidator.NO_PROOF);
    }

    @Test
    void missingOptionalFieldsAreValid() {
        VendorApplicationRequest minimal = new VendorApplicationRequest("Lotus Studio", "+94771234567", "PHOTOGRAPHER",
                "COLOMBO", null, "https://facebook.com/lotus");
        assertValid(minimal, null);
    }

    // ---- Required fields ----

    @Test
    void missingDataPart() {
        assertErrors(null, pdf(), "data", "must not be null");
    }

    @Test
    void missingBusinessName() {
        VendorApplicationRequest r = new VendorApplicationRequest(" ", "+94771234567", "PHOTOGRAPHER", "COLOMBO", null,
                "https://facebook.com/lotus");
        assertErrors(r, null, "businessName", "must not be blank");
    }

    @Test
    void tooLongBusinessName() {
        VendorApplicationRequest r = new VendorApplicationRequest("x".repeat(121), "+94771234567", "PHOTOGRAPHER",
                "COLOMBO", null, "https://facebook.com/lotus");
        assertErrors(r, null, "businessName", "size must be between 0 and 120");
    }

    @Test
    void missingPhone() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", null, "PHOTOGRAPHER", "COLOMBO", null,
                "https://facebook.com/lotus");
        assertErrors(r, null, "phone", "must not be blank");
    }

    @Test
    void badPhone() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "077-123", "PHOTOGRAPHER", "COLOMBO",
                null, "https://facebook.com/lotus");
        assertErrors(r, null, "phone", "must be 9 to 15 digits, optionally starting with +");
    }

    // SMW-121 moved the phone rule into VendorFieldRules: the same numbers must still pass or fail
    @ParameterizedTest
    @ValueSource(strings = { "+94771234567", "0771234567", "94771234567", "123456789", "+123456789012345" })
    void validPhonesAreStillAccepted(String phone) {
        assertValid(withPhone(request(), phone), pdf());
    }

    @ParameterizedTest
    @ValueSource(strings = { "077-123", "12345678", "+1234567890123456", "077 123 4567", "abcdefghij",
            "++94771234567" })
    void badPhonesAreStillRejected(String phone) {
        assertErrors(withPhone(request(), phone), pdf(), "phone", "must be 9 to 15 digits, optionally starting with +");
    }

    @Test
    void missingCategoryGivesOnlyOneError() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "", "COLOMBO", null,
                "https://facebook.com/lotus");
        assertErrors(r, null, "category", "must not be blank");
    }

    @Test
    void missingDistrictGivesOnlyOneError() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "PHOTOGRAPHER", null,
                null, "https://facebook.com/lotus");
        assertErrors(r, null, "district", "must not be blank");
    }

    // ---- Field rules ----

    @Test
    void descriptionOver2000Chars() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "PHOTOGRAPHER",
                "COLOMBO", "x".repeat(2001), "https://facebook.com/lotus");
        assertErrors(r, null, "description", "size must be between 0 and 2000");
    }

    @Test
    void descriptionOfExactly2000CharsIsValid() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "PHOTOGRAPHER",
                "COLOMBO", "x".repeat(2000), "https://facebook.com/lotus");
        assertValid(r, null);
    }

    @Test
    void httpLinkIsRejected() {
        assertErrors(withLink(request(), "http://facebook.com/lotus"), pdf(), "socialLink",
                "must be a link starting with https://");
    }

    @Test
    void linkOver500CharsIsRejected() {
        assertErrors(withLink(request(), "https://example.com/" + "a".repeat(481)), pdf(), "socialLink",
                "size must be between 0 and 500");
    }

    @Test
    void unknownCategory() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "SPACESHIP",
                "COLOMBO", null, "https://facebook.com/lotus");
        assertErrors(r, null, "category", ValidApplicationValidator.UNKNOWN_CATEGORY);
    }

    @Test
    void inactiveCategory() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "OLD_CATEGORY",
                "COLOMBO", null, "https://facebook.com/lotus");
        assertErrors(r, null, "category", ValidApplicationValidator.UNKNOWN_CATEGORY);
    }

    @Test
    void badDistrict() {
        VendorApplicationRequest r = new VendorApplicationRequest("Lotus Studio", "+94771234567", "PHOTOGRAPHER",
                "colombo", null, "https://facebook.com/lotus");
        assertErrors(r, null, "district", ValidApplicationValidator.UNKNOWN_DISTRICT);
    }

    // ---- Proof ----

    @Test
    void noProofAtAll() {
        assertErrors(withLink(request(), null), null, "proof", ValidApplicationValidator.NO_PROOF);
    }

    @Test
    void blankLinkAndNoFileIsNoProof() {
        assertErrors(withLink(request(), "  "), null, "proof", ValidApplicationValidator.NO_PROOF);
    }

    @Test
    void fakePdf() {
        MockMultipartFile png = new MockMultipartFile("proof", "proof.pdf", "application/pdf",
                PdfSignatureTest.PNG_BYTES);
        assertErrors(request(), png, "proof", ValidApplicationValidator.NOT_A_PDF);
    }

    @Test
    void zeroByteFileWithNameIsEmptyPdf() {
        MockMultipartFile empty = new MockMultipartFile("proof", "proof.pdf", "application/pdf", new byte[0]);
        // A link is there, but a broken file is still an error
        assertErrors(request(), empty, "proof", ValidApplicationValidator.EMPTY_PDF);
    }

    // ---- Size (413) ----

    @Test
    void fileOverTenMegabytesIsTooLarge() {
        assertThatThrownBy(() -> applicationValidator.validate(request(), pdfOfSize(10L * 1024 * 1024 + 1)))
                .isInstanceOf(FileTooLargeException.class)
                .hasMessage(VendorApplicationValidator.PROOF_TOO_LARGE);
    }

    @Test
    void fileOfExactlyTenMegabytesIsValid() {
        assertValid(request(), pdfOfSize(10L * 1024 * 1024));
    }

    @Test
    void tooLargeComesBeforeFieldErrors() {
        VendorApplicationRequest broken = new VendorApplicationRequest("", "abc", "SPACESHIP", "MARS", null, null);
        assertThatThrownBy(() -> applicationValidator.validate(broken, pdfOfSize(11L * 1024 * 1024)))
                .isInstanceOf(FileTooLargeException.class);
    }

    @Test
    void allErrorsAreReportedTogether() {
        VendorApplicationRequest r = new VendorApplicationRequest("", "abc", "SPACESHIP", "MARS", null, null);
        assertThatThrownBy(() -> applicationValidator.validate(r, null))
                .isInstanceOfSatisfying(ConstraintViolationException.class, ex -> assertThat(
                        ex.getConstraintViolations().stream().map(v -> v.getPropertyPath().toString()))
                        .containsExactlyInAnyOrder("data.businessName", "data.phone", "category", "district", "proof"));
    }

    // ---- Through the real handler ----

    @Test
    void fieldErrorsHavePlainFieldNames() {
        VendorApplicationRequest r = new VendorApplicationRequest("", "+94771234567", "SPACESHIP", "COLOMBO", null,
                null);
        ConstraintViolationException ex = (ConstraintViolationException) org.assertj.core.api.Assertions
                .catchThrowable(() -> applicationValidator.validate(r, null));

        MockHttpServletRequest http = new MockHttpServletRequest("POST", "/api/v1/vendor-applications");
        ResponseEntity<ErrorResponse> response = new GlobalExceptionHandler().handleConstraintViolation(ex, http);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().message()).isEqualTo("Validation failed");
        assertThat(response.getBody().code()).isNull();
        assertThat(response.getBody().fieldErrors())
                .extracting(ErrorResponse.FieldError::field)
                .containsExactlyInAnyOrder("businessName", "category", "proof");
    }

    // ---- 409 check ----

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "APPROVED", "SUSPENDED" })
    void existingVendorThatIsNotRejectedGets409(VendorStatus status) {
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.of(vendor(status)));

        assertThatThrownBy(() -> applicationValidator.checkCanApply(USER_ID))
                .isInstanceOfSatisfying(DuplicateResourceException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED);
                    assertThat(ex.getMessage()).isEqualTo(VendorApplicationValidator.NOT_ALLOWED);
                });
    }

    @Test
    void rejectedVendorCanReapply() {
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.of(vendor(VendorStatus.REJECTED)));
        assertThatCode(() -> applicationValidator.checkCanApply(USER_ID)).doesNotThrowAnyException();
    }

    @Test
    void newVendorCanApply() {
        when(vendorRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());
        assertThatCode(() -> applicationValidator.checkCanApply(USER_ID)).doesNotThrowAnyException();
    }

    // ---- Helpers ----

    private void assertValid(VendorApplicationRequest data, MultipartFile proof) {
        assertThatCode(() -> applicationValidator.validate(data, proof)).doesNotThrowAnyException();
    }

    // Exactly one error, on this field, with this message
    private void assertErrors(VendorApplicationRequest data, MultipartFile proof, String field, String message) {
        assertThatThrownBy(() -> applicationValidator.validate(data, proof))
                .isInstanceOfSatisfying(ConstraintViolationException.class, ex -> {
                    assertThat(ex.getConstraintViolations()).hasSize(1);
                    var violation = ex.getConstraintViolations().iterator().next();
                    assertThat(lastNode(violation.getPropertyPath().toString())).isEqualTo(field);
                    assertThat(violation.getMessage()).isEqualTo(message);
                });
    }

    private static String lastNode(String path) {
        List<String> parts = List.of(path.split("\\."));
        return parts.get(parts.size() - 1);
    }

    private static VendorApplicationRequest request() {
        return new VendorApplicationRequest("Lotus Studio", "+94771234567", "PHOTOGRAPHER", "COLOMBO",
                "Wedding photos in Colombo", "https://facebook.com/lotus");
    }

    private static VendorApplicationRequest withLink(VendorApplicationRequest r, String link) {
        return new VendorApplicationRequest(r.businessName(), r.phone(), r.category(), r.district(), r.description(),
                link);
    }

    private static VendorApplicationRequest withPhone(VendorApplicationRequest r, String phone) {
        return new VendorApplicationRequest(r.businessName(), phone, r.category(), r.district(), r.description(),
                r.socialLink());
    }

    private static MockMultipartFile pdf() {
        return new MockMultipartFile("proof", "proof.pdf", "application/pdf", PdfSignatureTest.PDF_BYTES);
    }

    // Real PDF bytes but a reported size, so the test doesn't need 10MB of memory
    private static MockMultipartFile pdfOfSize(long size) {
        return new MockMultipartFile("proof", "proof.pdf", "application/pdf", PdfSignatureTest.PDF_BYTES) {
            @Override
            public long getSize() {
                return size;
            }
        };
    }

    private static VendorCategory category(String code, boolean active) {
        VendorCategory category = new VendorCategory();
        category.setCode(code);
        category.setActive(active);
        return category;
    }

    private static Vendor vendor(VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setStatus(status);
        return vendor;
    }
}
