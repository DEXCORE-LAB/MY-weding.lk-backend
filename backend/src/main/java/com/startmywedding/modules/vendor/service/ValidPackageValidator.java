package com.startmywedding.modules.vendor.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.PackageCreateRequest;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.PackageVisibility;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ValidPackageValidator implements ConstraintValidator<ValidPackage, PackageSubmission> {

    static final String COUPLE_REQUIRED = "Choose the couple for a private package";
    static final String COUPLE_NOT_ALLOWED = "A public package can't be made for a couple";
    static final String UNKNOWN_COUPLE = "Unknown couple";
    static final String UNKNOWN_FIELD = "Unknown field for this category";
    static final String REQUIRED = "This field is required";
    static final String NOT_WHOLE_NUMBER = "Must be a whole number of 0 or more";
    static final String NOT_NUMBER = "Must be a number of 0 or more with at most 2 decimals";
    static final String NOT_BOOLEAN = "Must be true or false";
    static final String TEXT_TOO_LONG = "Must be at most 255 characters";

    static final int MAX_TEXT = 255;

    private static final Pattern WHOLE_NUMBER = Pattern.compile("\\d{1,9}");
    private static final Pattern DECIMAL = Pattern.compile("\\d{1,10}(\\.\\d{1,2})?");

    private final UserService userService;
    private final VendorCouples vendorCouples;

    public ValidPackageValidator(UserService userService, VendorCouples vendorCouples) {
        this.userService = userService;
        this.vendorCouples = vendorCouples;
    }

    @Override
    public boolean isValid(PackageSubmission submission, ConstraintValidatorContext context) {
        if (submission == null || submission.data() == null) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        boolean valid = true;

        if (submission.data() instanceof PackageCreateRequest create) {
            valid &= checkCouple(create, submission.vendorId(), context);
        }
        valid &= checkAttributes(submission.categoryAttributes(), submission.data().attributes(), context);
        return valid;
    }

    private boolean checkCouple(PackageCreateRequest create, Long vendorId, ConstraintValidatorContext context) {
        Long couple = create.coupleUserId();
        if (create.visibility() == PackageVisibility.PUBLIC && couple != null) {
            return fail(context, "coupleUserId", COUPLE_NOT_ALLOWED);
        }
        if (create.visibility() == PackageVisibility.PRIVATE) {
            if (couple == null) {
                return fail(context, "coupleUserId", COUPLE_REQUIRED);
            }
            // SMW-134: also only a couple who sent this vendor a request; same answer, so ids can't be probed
            if (!isActiveCouple(couple) || !vendorCouples.hasRequested(vendorId, couple)) {
                return fail(context, "coupleUserId", UNKNOWN_COUPLE);
            }
        }
        return true;
    }

    // Only an active COUPLE account; anything else looks the same to the vendor
    private boolean isActiveCouple(Long userId) {
        return userService.findAccountById(userId)
                .map(account -> account.role() == Role.COUPLE && account.active())
                .orElse(false);
    }

    private static boolean checkAttributes(List<CategoryAttribute> categoryAttributes, Map<String, String> values,
            ConstraintValidatorContext context) {
        List<CategoryAttribute> allowed = categoryAttributes == null ? List.of() : categoryAttributes;
        Map<String, String> given = values == null ? Map.of() : values;
        Set<String> keys = allowed.stream().map(CategoryAttribute::getAttrKey).collect(Collectors.toSet());
        boolean valid = true;

        for (String key : given.keySet()) {
            if (!keys.contains(key)) {
                valid = fail(context, "attributes." + key, UNKNOWN_FIELD);
            }
        }
        for (CategoryAttribute attribute : allowed) {
            String value = trimmed(given.get(attribute.getAttrKey()));
            if (value == null) {
                if (attribute.isRequired()) {
                    valid = fail(context, "attributes." + attribute.getAttrKey(), REQUIRED);
                }
                continue;
            }
            String problem = typeProblem(attribute, value);
            if (problem != null) {
                valid = fail(context, "attributes." + attribute.getAttrKey(), problem);
            }
        }
        return valid;
    }

    // Null means the value fits the field's data type
    private static String typeProblem(CategoryAttribute attribute, String value) {
        return switch (attribute.getDataType()) {
            case INTEGER -> WHOLE_NUMBER.matcher(value).matches() ? null : NOT_WHOLE_NUMBER;
            case DECIMAL -> DECIMAL.matcher(value).matches() ? null : NOT_NUMBER;
            case BOOLEAN -> value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false") ? null : NOT_BOOLEAN;
            case TEXT -> value.length() <= MAX_TEXT ? null : TEXT_TOO_LONG;
        };
    }

    // Blank counts as not given
    static String trimmed(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static boolean fail(ConstraintValidatorContext context, String field, String message) {
        context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
        return false;
    }
}
