package com.startmywedding.modules.vendor.dto.response;

/**
 * Short category info shown on vendor cards and the vendor page.
 */
public record CategorySummary(
        Long id,
        String code,
        String name) {
}
