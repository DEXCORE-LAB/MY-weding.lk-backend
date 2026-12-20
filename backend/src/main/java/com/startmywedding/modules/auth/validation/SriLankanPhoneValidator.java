package com.startmywedding.modules.auth.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class SriLankanPhoneValidator implements ConstraintValidator<SriLankanPhone, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // Null and blank are @NotBlank's job, so a missing phone gets one error, not two
        if (value == null || value.isBlank()) {
            return true;
        }
        return SriLankanPhoneNumbers.isValid(value);
    }
}
