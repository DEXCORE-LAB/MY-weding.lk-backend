package com.startmywedding.modules.vendor.service;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

// Couple and category field rules of a package; errors go to coupleUserId and attributes.<key>
@Documented
@Constraint(validatedBy = ValidPackageValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPackage {

    String message() default "Invalid package";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
