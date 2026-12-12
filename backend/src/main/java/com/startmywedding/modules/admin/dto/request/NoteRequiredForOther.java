package com.startmywedding.modules.admin.dto.request;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.startmywedding.modules.vendor.entity.RejectionReason;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * "OTHER" alone tells the vendor nothing, so it needs a note. The error is reported on the note field.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = NoteRequiredForOther.Validator.class)
public @interface NoteRequiredForOther {

    String message() default "is required when the reason is OTHER";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NoteRequiredForOther, RejectApplicationRequest> {

        @Override
        public boolean isValid(RejectApplicationRequest request, ConstraintValidatorContext context) {
            if (request == null || request.reasons() == null
                    || !request.reasons().contains(RejectionReason.OTHER)
                    || (request.note() != null && !request.note().isBlank())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("note")
                    .addConstraintViolation();
            return false;
        }
    }
}
