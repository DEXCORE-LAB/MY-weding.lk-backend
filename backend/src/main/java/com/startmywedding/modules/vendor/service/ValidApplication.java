package com.startmywedding.modules.vendor.service;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

// Category, district and proof rules of a vendor application; errors go to those field names
@Documented
@Constraint(validatedBy = ValidApplicationValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidApplication {

    String message() default "Invalid vendor application";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
