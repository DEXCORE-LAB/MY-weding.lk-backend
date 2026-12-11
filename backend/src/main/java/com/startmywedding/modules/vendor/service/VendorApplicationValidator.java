package com.startmywedding.modules.vendor.service;

import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.FileTooLargeException;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

/**
 * Checks a vendor application AFTER the token check (SMW-96). Changes nothing.
 * Field problems throw ConstraintViolationException, which GlobalExceptionHandler turns into 400 fieldErrors.
 */
@Component
public class VendorApplicationValidator {

    static final String NOT_ALLOWED = "You already have an application or vendor profile";
    // Same as Spring's "10MB" multipart limit
    static final long MAX_PROOF_BYTES = 10L * 1024 * 1024;
    static final String PROOF_TOO_LARGE = "Proof PDF is over 10MB";

    private final Validator validator;
    private final VendorRepository vendorRepository;

    public VendorApplicationValidator(Validator validator, VendorRepository vendorRepository) {
        this.validator = validator;
        this.vendorRepository = vendorRepository;
    }

    // 409 unless the user has no vendor profile yet or it was REJECTED (re-apply)
    public void checkCanApply(Long userId) {
        vendorRepository.findByUserId(userId)
                .filter(vendor -> vendor.getStatus() != VendorStatus.REJECTED)
                .ifPresent(vendor -> {
                    throw new DuplicateResourceException(NOT_ALLOWED,
                            VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED);
                });
    }

    // All field and proof rules at once, so the form can show every error together
    public ApplicationSubmission validate(VendorApplicationRequest data, MultipartFile proof) {
        // Too big comes first (413), before we read any bytes for the PDF check
        if (proof != null && proof.getSize() > MAX_PROOF_BYTES) {
            throw new FileTooLargeException(PROOF_TOO_LARGE);
        }
        ApplicationSubmission submission = new ApplicationSubmission(data, proof);
        Set<ConstraintViolation<ApplicationSubmission>> violations = validator.validate(submission);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return submission;
    }
}
