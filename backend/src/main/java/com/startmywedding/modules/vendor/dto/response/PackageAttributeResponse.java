package com.startmywedding.modules.vendor.dto.response;

import com.startmywedding.modules.vendor.entity.AttributeDataType;

/**
 * One category field value of a package. value is stored as text.
 */
public record PackageAttributeResponse(
        String key,
        String label,
        AttributeDataType dataType,
        String unit,
        String value) {
}
