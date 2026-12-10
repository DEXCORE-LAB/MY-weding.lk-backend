package com.startmywedding.modules.vendor.service.adapter;

import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import jakarta.validation.constraints.AssertTrue;

/**
 * TODO(SMW-91): placeholder until KL's private document storage is merged; part 2 deletes this class.
 * A PDF gives 400 fieldErrors on "proof" before the token is used, so the vendor can retry with a link.
 */
@Component
public class NotConnectedProofStorage implements ApplicationProofStorage {

    // TODO(SMW-91): goes away with this class
    static final String UPLOAD_UNAVAILABLE = "Document upload isn't available yet – please add a social media link.";

    private final Validator validator;

    public NotConnectedProofStorage(Validator validator) {
        this.validator = validator;
    }

    // Always fails, so the existing handler answers 400 with fieldErrors[proof]
    @Override
    public String storePrivate(MultipartFile file) {
        Set<ConstraintViolation<UploadUnavailable>> violations = validator.validate(new UploadUnavailable(false));
        throw new ConstraintViolationException(violations);
    }

    // Nothing is ever stored, so there is nothing to delete
    @Override
    public void delete(String key) {
    }

    // TODO(SMW-91): only here to build the "proof" field error
    record UploadUnavailable(@AssertTrue(message = UPLOAD_UNAVAILABLE) boolean proof) {
    }
}
