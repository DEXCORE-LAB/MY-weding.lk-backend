package com.startmywedding.modules.vendor.service;

import com.startmywedding.modules.vendor.entity.CategoryAttribute;

/**
 * One checked category value, ready to save.
 */
public record PackageAttributeInput(CategoryAttribute attribute, String value) {
}
