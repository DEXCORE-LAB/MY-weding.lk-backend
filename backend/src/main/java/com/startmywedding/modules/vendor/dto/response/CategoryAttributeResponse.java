package com.startmywedding.modules.vendor.dto.response;

import com.startmywedding.modules.vendor.entity.AttributeDataType;

/**
 * One package field of a category, so the frontend can build forms and labels.
 */
public record CategoryAttributeResponse(
        String key,
        String label,
        AttributeDataType dataType,
        String unit,
        boolean required) {
}
