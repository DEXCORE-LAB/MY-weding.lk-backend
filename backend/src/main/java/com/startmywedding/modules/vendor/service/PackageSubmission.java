package com.startmywedding.modules.vendor.service;

import java.util.List;

import com.startmywedding.modules.vendor.dto.request.PackageFields;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * A create or update request plus the vendor's category fields, validated in one go.
 */
@ValidPackage
public record PackageSubmission(
        @NotNull @Valid PackageFields data,
        List<CategoryAttribute> categoryAttributes) {
}
