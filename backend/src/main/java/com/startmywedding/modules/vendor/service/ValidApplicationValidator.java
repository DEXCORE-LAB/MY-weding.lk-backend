package com.startmywedding.modules.vendor.service;

import java.util.Arrays;

import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Rules that plain annotations can't express. Spring creates this and injects the repository.
 * Blank category/district are left to @NotBlank, so each problem gives one error.
 */
public class ValidApplicationValidator implements ConstraintValidator<ValidApplication, ApplicationSubmission> {

    static final String NO_PROOF = "Add a PDF document or a social link";
    static final String EMPTY_PDF = "PDF file is empty";
    static final String NOT_A_PDF = "Proof must be a PDF file";
    static final String UNKNOWN_CATEGORY = "Unknown category";
    static final String UNKNOWN_DISTRICT = "Unknown district";

    private final VendorCategoryRepository categoryRepository;

    public ValidApplicationValidator(VendorCategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Override
    public boolean isValid(ApplicationSubmission submission, ConstraintValidatorContext context) {
        if (submission == null) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        boolean valid = true;

        VendorApplicationRequest data = submission.data();
        if (data != null) {
            if (isFilled(data.category()) && !isActiveCategory(data.category())) {
                valid = fail(context, "category", UNKNOWN_CATEGORY);
            }
            if (isFilled(data.district()) && !isDistrict(data.district())) {
                valid = fail(context, "district", UNKNOWN_DISTRICT);
            }
        }

        if (submission.hasProofFile()) {
            if (submission.proof().isEmpty()) {
                valid = fail(context, "proof", EMPTY_PDF);
            } else if (!PdfSignature.isPdf(submission.proof())) {
                valid = fail(context, "proof", NOT_A_PDF);
            }
        } else if (!submission.hasSocialLink()) {
            valid = fail(context, "proof", NO_PROOF);
        }
        return valid;
    }

    // Inactive categories are hidden from /categories, so they can't be chosen either
    private boolean isActiveCategory(String code) {
        return categoryRepository.findByCode(code).map(VendorCategory::isActive).orElse(false);
    }

    // Exact code, same as the /vendors district filter
    private static boolean isDistrict(String code) {
        return Arrays.stream(District.values()).anyMatch(d -> d.name().equals(code));
    }

    private static boolean isFilled(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean fail(ConstraintValidatorContext context, String field, String message) {
        context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
        return false;
    }
}
