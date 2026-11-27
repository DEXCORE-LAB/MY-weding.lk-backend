package com.startmywedding.modules.vendor.dto.response;

import java.util.List;

/**
 * A category with its package fields, for GET /api/v1/categories.
 */
public record CategoryResponse(
        Long id,
        String code,
        String name,
        String description,
        List<CategoryAttributeResponse> attributes) {
}
