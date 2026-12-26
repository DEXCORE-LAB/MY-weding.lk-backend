package com.startmywedding.modules.vendor.service;

import java.util.List;

import com.startmywedding.modules.vendor.dto.request.PackageFields;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * A create or update request plus the vendor's category fields, validated in one go.
 * vendorId is the vendor making the package; a private package's couple must have sent them a request (SMW-134).
 */
@ValidPackage
public record PackageSubmission(
        @NotNull @Valid PackageFields data,
        List<CategoryAttribute> categoryAttributes,
        Long vendorId) {
}
