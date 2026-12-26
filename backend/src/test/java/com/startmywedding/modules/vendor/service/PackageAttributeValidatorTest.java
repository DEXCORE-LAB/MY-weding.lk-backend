package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.hibernate.validator.HibernateValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import com.startmywedding.common.exception.GlobalExceptionHandler;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.PackageCreateRequest;
import com.startmywedding.modules.vendor.dto.request.PackageFields;
import com.startmywedding.modules.vendor.dto.request.PackageUpdateRequest;
import com.startmywedding.modules.vendor.entity.AttributeDataType;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.PackageVisibility;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

// Real Hibernate Validator, mocked UserService: no database, no Spring context.
// Errors are read through the real GlobalExceptionHandler, so the field names are the ones the client gets.
class PackageAttributeValidatorTest {

    private static final Long COUPLE = 50L;
    private static final Long VENDOR_USER = 51L;
    private static final Long INACTIVE_COUPLE = 52L;
    // SMW-134: an active couple who never sent our vendor a request
    private static final Long STRANGER_COUPLE = 53L;
    private static final Long VENDOR = 7L;
    private static final Long OTHER_VENDOR = 8L;

    // Photographer-like fields, deliberately not in display order in the list
    private static final CategoryAttribute HOURS = attribute("coverage_hours", AttributeDataType.INTEGER, true, 1);
    private static final CategoryAttribute RATE = attribute("extra_hour_rate", AttributeDataType.DECIMAL, false, 2);
    private static final CategoryAttribute ALBUM = attribute("album_included", AttributeDataType.BOOLEAN, false, 3);
    private static final CategoryAttribute NOTES = attribute("notes", AttributeDataType.TEXT, false, 4);
    private static final List<CategoryAttribute> FIELDS = List.of(HOURS, RATE, ALBUM, NOTES);

    private final UserService userService = mock(UserService.class);
    private final VendorCouples vendorCouples = mock(VendorCouples.class);
    private ValidatorFactory factory;
    private PackageAttributeValidator packageValidator;

    @BeforeEach
    void setUp() {
        when(userService.findAccountById(anyLong())).thenReturn(Optional.empty());
        when(userService.findAccountById(COUPLE)).thenReturn(Optional.of(account(COUPLE, Role.COUPLE, true)));
        when(userService.findAccountById(VENDOR_USER)).thenReturn(Optional.of(account(VENDOR_USER, Role.VENDOR, true)));
        when(userService.findAccountById(INACTIVE_COUPLE))
                .thenReturn(Optional.of(account(INACTIVE_COUPLE, Role.COUPLE, false)));
        when(userService.findAccountById(STRANGER_COUPLE))
                .thenReturn(Optional.of(account(STRANGER_COUPLE, Role.COUPLE, true)));
        // Everyone but the stranger sent our vendor a request, so the account checks are tested on their own
        for (Long userId : List.of(COUPLE, VENDOR_USER, INACTIVE_COUPLE, 999L)) {
            when(vendorCouples.hasRequested(VENDOR, userId)).thenReturn(true);
        }

        // Hands our validator the mocked UserService, like Spring injects the real one; English messages everywhere
        var configuration = Validation.byProvider(HibernateValidator.class).configure().defaultLocale(Locale.ENGLISH);
        ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
        factory = configuration.constraintValidatorFactory(new ConstraintValidatorFactory() {
            @Override
            @SuppressWarnings("unchecked")
            public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
                if (key == ValidPackageValidator.class) {
                    return (T) new ValidPackageValidator(userService, vendorCouples);
                }
                return defaults.getInstance(key);
            }

            @Override
            public void releaseInstance(ConstraintValidator<?, ?> instance) {
            }
        }).buildValidatorFactory();
        packageValidator = new PackageAttributeValidator(factory.getValidator());
    }

    @AfterEach
    void tearDown() {
        factory.close();
    }

    // ---- happy paths ----

    @Test
    void validPublicPackageReturnsCleanValuesInCategoryOrder() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("notes", "  Two photographers  ");
        values.put("album_included", "TRUE");
        values.put("extra_hour_rate", "");
        values.put("coverage_hours", " 8 ");

        List<PackageAttributeInput> inputs = packageValidator.validate(create(PackageVisibility.PUBLIC, null, values),
                FIELDS, VENDOR);

        assertThat(inputs).extracting(i -> i.attribute().getAttrKey(), PackageAttributeInput::value)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("coverage_hours", "8"),
                        org.assertj.core.groups.Tuple.tuple("album_included", "true"),
                        org.assertj.core.groups.Tuple.tuple("notes", "Two photographers"));
        verify(userService, never()).findAccountById(anyLong());
    }

    @Test
    void validPrivatePackageForAnActiveCouple() {
        assertThat(packageValidator.validate(create(PackageVisibility.PRIVATE, COUPLE, Map.of("coverage_hours", "6")),
                FIELDS, VENDOR)).hasSize(1);
    }

    @Test
    void validUpdateWithoutCoupleFields() {
        PackageUpdateRequest update = new PackageUpdateRequest("Gold", null, new BigDecimal("75000.50"), 20,
                Map.of("coverage_hours", "10", "extra_hour_rate", "2500.5"));

        assertThat(packageValidator.validate(update, FIELDS, VENDOR)).extracting(PackageAttributeInput::value)
                .containsExactly("10", "2500.5");
    }

    @Test
    void noAttributesIsFineWhenNothingIsRequired() {
        assertThat(packageValidator.validate(create(PackageVisibility.PUBLIC, null, null), List.of(RATE, NOTES),
                VENDOR)).isEmpty();
    }

    // ---- plain fields ----

    @Test
    void plainFieldRulesOnCreate() {
        PackageCreateRequest r = new PackageCreateRequest(" ", "x".repeat(2001), new BigDecimal("0"), 9, null, null,
                Map.of("coverage_hours", "8"));

        assertThat(errors(r)).containsOnlyKeys("name", "description", "price", "advancePercent", "visibility");
    }

    @Test
    void plainFieldRulesOnUpdate() {
        PackageUpdateRequest r = new PackageUpdateRequest("x".repeat(121), null, new BigDecimal("10.123"), 21,
                Map.of("coverage_hours", "8"));

        assertThat(errors(r)).containsOnlyKeys("name", "price", "advancePercent");
    }

    @Test
    void missingPriceAndAdvance() {
        PackageUpdateRequest r = new PackageUpdateRequest("Gold", null, null, null, Map.of("coverage_hours", "8"));

        assertThat(errors(r)).containsOnlyKeys("price", "advancePercent");
    }

    @Test
    void priceOfOneCentAndAdvanceLimitsAreValid() {
        assertThat(packageValidator.validate(new PackageUpdateRequest("Gold", null, new BigDecimal("0.01"), 10,
                Map.of("coverage_hours", "8")), FIELDS, VENDOR)).hasSize(1);
        assertThat(packageValidator.validate(new PackageUpdateRequest("Gold", null, new BigDecimal("9999999999.99"),
                20, Map.of("coverage_hours", "8")), FIELDS, VENDOR)).hasSize(1);
    }

    // ---- couple ----

    @Test
    void publicPackageCantHaveACouple() {
        assertThat(errors(create(PackageVisibility.PUBLIC, COUPLE, Map.of("coverage_hours", "8"))))
                .containsExactly(Map.entry("coupleUserId", ValidPackageValidator.COUPLE_NOT_ALLOWED));
    }

    @Test
    void privatePackageNeedsACouple() {
        assertThat(errors(create(PackageVisibility.PRIVATE, null, Map.of("coverage_hours", "8"))))
                .containsExactly(Map.entry("coupleUserId", ValidPackageValidator.COUPLE_REQUIRED));
    }

    @ParameterizedTest
    @ValueSource(longs = { 999L, 51L, 52L })
    void privatePackageNeedsAnActiveCoupleAccount(long userId) {
        // unknown user, a vendor, an inactive couple: all the same answer
        assertThat(errors(create(PackageVisibility.PRIVATE, userId, Map.of("coverage_hours", "8"))))
                .containsExactly(Map.entry("coupleUserId", ValidPackageValidator.UNKNOWN_COUPLE));
    }

    @Test
    void privatePackageNeedsACoupleWhoSentThisVendorARequest() {
        // SMW-134: an active couple, but never asked this vendor: same answer as an unknown id
        assertThat(errors(create(PackageVisibility.PRIVATE, STRANGER_COUPLE, Map.of("coverage_hours", "8"))))
                .containsExactly(Map.entry("coupleUserId", ValidPackageValidator.UNKNOWN_COUPLE));
    }

    @Test
    void aRequestToAnotherVendorDoesntCount() {
        ConstraintViolationException ex = catchThrowableOfType(ConstraintViolationException.class,
                () -> packageValidator.validate(create(PackageVisibility.PRIVATE, COUPLE,
                        Map.of("coverage_hours", "8")), FIELDS, OTHER_VENDOR));
        assertThat(ex).isNotNull();
        verify(vendorCouples).hasRequested(OTHER_VENDOR, COUPLE);
    }

    @Test
    void updateNeverAsksAboutTheCouple() {
        // SMW-134: a private package made before this rule can still be edited
        packageValidator.validate(new PackageUpdateRequest("Gold", null, new BigDecimal("75000"), 15,
                Map.of("coverage_hours", "8")), FIELDS, VENDOR);
        verify(vendorCouples, never()).hasRequested(anyLong(), anyLong());
    }

    // ---- category fields ----

    @Test
    void unknownFieldIsRejected() {
        assertThat(errors(create(PackageVisibility.PUBLIC, null, Map.of("coverage_hours", "8", "max_guests", "300"))))
                .containsExactly(Map.entry("attributes.max_guests", ValidPackageValidator.UNKNOWN_FIELD));
    }

    @Test
    void requiredFieldMissingOrBlank() {
        assertThat(errors(create(PackageVisibility.PUBLIC, null, Map.of())))
                .containsExactly(Map.entry("attributes.coverage_hours", ValidPackageValidator.REQUIRED));
        assertThat(errors(create(PackageVisibility.PUBLIC, null, Map.of("coverage_hours", "  "))))
                .containsExactly(Map.entry("attributes.coverage_hours", ValidPackageValidator.REQUIRED));
        assertThat(errors(create(PackageVisibility.PUBLIC, null, null)))
                .containsExactly(Map.entry("attributes.coverage_hours", ValidPackageValidator.REQUIRED));
    }

    @Test
    void nullValueForARequiredFieldIsMissing() {
        Map<String, String> values = new HashMap<>();
        values.put("coverage_hours", null);

        assertThat(errors(create(PackageVisibility.PUBLIC, null, values)))
                .containsExactly(Map.entry("attributes.coverage_hours", ValidPackageValidator.REQUIRED));
    }

    @ParameterizedTest
    @ValueSource(strings = { "abc", "-1", "1.5", "1234567890", "8 hours" })
    void integerFieldNeedsAWholeNumber(String value) {
        assertThat(errors(create(PackageVisibility.PUBLIC, null, Map.of("coverage_hours", value))))
                .containsExactly(Map.entry("attributes.coverage_hours", ValidPackageValidator.NOT_WHOLE_NUMBER));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "8", "123456789" })
    void integerFieldAcceptsWholeNumbers(String value) {
        assertThat(packageValidator.validate(create(PackageVisibility.PUBLIC, null, Map.of("coverage_hours", value)),
                FIELDS, VENDOR)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = { "1.234", "-2", "x", "1,5", "12345678901" })
    void decimalFieldNeedsANumber(String value) {
        assertThat(errors(create(PackageVisibility.PUBLIC, null,
                Map.of("coverage_hours", "8", "extra_hour_rate", value))))
                .containsExactly(Map.entry("attributes.extra_hour_rate", ValidPackageValidator.NOT_NUMBER));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "12.5", "2500.75" })
    void decimalFieldAcceptsNumbers(String value) {
        assertThat(packageValidator.validate(create(PackageVisibility.PUBLIC, null,
                Map.of("coverage_hours", "8", "extra_hour_rate", value)), FIELDS, VENDOR)).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = { "yes", "1", "truee" })
    void booleanFieldNeedsTrueOrFalse(String value) {
        assertThat(errors(create(PackageVisibility.PUBLIC, null, Map.of("coverage_hours", "8", "album_included", value))))
                .containsExactly(Map.entry("attributes.album_included", ValidPackageValidator.NOT_BOOLEAN));
    }

    @Test
    void textFieldIsLimitedTo255Characters() {
        assertThat(errors(create(PackageVisibility.PUBLIC, null,
                Map.of("coverage_hours", "8", "notes", "x".repeat(256)))))
                .containsExactly(Map.entry("attributes.notes", ValidPackageValidator.TEXT_TOO_LONG));
        assertThat(packageValidator.validate(create(PackageVisibility.PUBLIC, null,
                Map.of("coverage_hours", "8", "notes", "x".repeat(255))), FIELDS, VENDOR)).hasSize(2);
    }

    // ---- everything at once, through the real handler ----

    @Test
    void allProblemsAreReportedTogetherWithPlainFieldNames() {
        PackageCreateRequest r = new PackageCreateRequest("", null, new BigDecimal("50000"), 15,
                PackageVisibility.PRIVATE, null, Map.of("album_included", "maybe", "max_guests", "300"));

        ResponseEntity<ErrorResponse> response = handle(r);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().message()).isEqualTo("Validation failed");
        assertThat(response.getBody().fieldErrors()).extracting(ErrorResponse.FieldError::field)
                .containsExactlyInAnyOrder("name", "coupleUserId", "attributes.coverage_hours",
                        "attributes.album_included", "attributes.max_guests");
    }

    // ---- helpers ----

    private Map<String, String> errors(PackageFields data) {
        Map<String, String> result = new LinkedHashMap<>();
        handle(data).getBody().fieldErrors().forEach(e -> result.put(e.field(), e.message()));
        return result;
    }

    private ResponseEntity<ErrorResponse> handle(PackageFields data) {
        ConstraintViolationException ex = catchThrowableOfType(ConstraintViolationException.class,
                () -> packageValidator.validate(data, FIELDS, VENDOR));
        assertThat(ex).as("expected validation errors").isNotNull();
        MockHttpServletRequest http = new MockHttpServletRequest("POST", "/api/v1/vendor/packages");
        return new GlobalExceptionHandler().handleConstraintViolation(ex, http);
    }

    private static PackageCreateRequest create(PackageVisibility visibility, Long couple, Map<String, String> values) {
        return new PackageCreateRequest("Gold", "Full day", new BigDecimal("85000"), 15, visibility, couple, values);
    }

    private static CategoryAttribute attribute(String key, AttributeDataType type, boolean required, int order) {
        CategoryAttribute a = new CategoryAttribute();
        a.setAttrKey(key);
        a.setLabel(key);
        a.setDataType(type);
        a.setRequired(required);
        a.setDisplayOrder(order);
        return a;
    }

    private static UserAccount account(Long id, Role role, boolean active) {
        return new UserAccount(id, "user" + id + "@example.com", "hash", role, "Test User", active);
    }
}
