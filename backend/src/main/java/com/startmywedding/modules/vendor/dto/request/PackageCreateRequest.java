package com.startmywedding.modules.vendor.dto.request;

import java.math.BigDecimal;
import java.util.Map;

import com.startmywedding.modules.vendor.entity.PackageVisibility;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * New package. Visibility and couple can't change later. coupleUserId only for PRIVATE.
 */
public record PackageCreateRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 2000) String description,
        @NotNull @DecimalMin(value = "0.01", message = "must be greater than 0")
        @Digits(integer = 10, fraction = 2) BigDecimal price,
        @NotNull @Min(10) @Max(20) Integer advancePercent,
        @NotNull PackageVisibility visibility,
        Long coupleUserId,
        Map<String, String> attributes) implements PackageFields {
}
