package com.startmywedding.modules.vendor.service;

import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Everything that is validated in one go: the "data" part and the optional proof file.
 * Field errors keep plain names (businessName, proof, ...) in the ErrorResponse.
 */
@ValidApplication
public record ApplicationSubmission(
        @NotNull @Valid VendorApplicationRequest data,
        MultipartFile proof) {

    // An empty part without a file name is what a form sends when no file was chosen
    public boolean hasProofFile() {
        if (proof == null) {
            return false;
        }
        String name = proof.getOriginalFilename();
        return !(proof.isEmpty() && (name == null || name.isBlank()));
    }

    public boolean hasSocialLink() {
        return data != null && data.socialLink() != null && !data.socialLink().isBlank();
    }
}
