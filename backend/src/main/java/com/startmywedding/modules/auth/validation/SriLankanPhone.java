package com.startmywedding.modules.auth.validation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Must be a Sri Lankan mobile number (see SriLankanPhoneNumbers for the accepted formats).
 * Null is valid, so combine it with @NotBlank when the field is required.
 */
@Documented
@Constraint(validatedBy = SriLankanPhoneValidator.class)
@Target({ FIELD, PARAMETER, RECORD_COMPONENT })
@Retention(RUNTIME)
public @interface SriLankanPhone {

    String message() default "must be a Sri Lankan mobile number, e.g. +94 77 123 4567";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
