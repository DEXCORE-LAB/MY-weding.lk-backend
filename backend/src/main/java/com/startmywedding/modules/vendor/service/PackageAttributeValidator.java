package com.startmywedding.modules.vendor.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.startmywedding.modules.vendor.dto.request.PackageFields;
import com.startmywedding.modules.vendor.entity.AttributeDataType;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

/**
 * Checks a package request against the vendor's category fields.
 * Problems throw ConstraintViolationException, which GlobalExceptionHandler turns into 400 fieldErrors.
 */
@Component
public class PackageAttributeValidator {

    private final Validator validator;

    public PackageAttributeValidator(Validator validator) {
        this.validator = validator;
    }

    // Returns the values to save: trimmed, blanks dropped, booleans lower case, in the category's order.
    // vendorId = the vendor making the package (private package couple check, SMW-134)
    public List<PackageAttributeInput> validate(PackageFields data, List<CategoryAttribute> categoryAttributes,
            Long vendorId) {
        PackageSubmission submission = new PackageSubmission(data, categoryAttributes, vendorId);
        Set<ConstraintViolation<PackageSubmission>> violations = validator.validate(submission);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return toInputs(data.attributes(), categoryAttributes);
    }

    private static List<PackageAttributeInput> toInputs(Map<String, String> values,
            List<CategoryAttribute> categoryAttributes) {
        List<PackageAttributeInput> inputs = new ArrayList<>();
        if (values == null) {
            return inputs;
        }
        for (CategoryAttribute attribute : categoryAttributes) {
            String value = ValidPackageValidator.trimmed(values.get(attribute.getAttrKey()));
            if (value == null) {
                continue;
            }
            if (attribute.getDataType() == AttributeDataType.BOOLEAN) {
                value = value.toLowerCase(Locale.ROOT);
            }
            inputs.add(new PackageAttributeInput(attribute, value));
        }
        return inputs;
    }
}
