package com.startmywedding.modules.vendor.dto.request;

import java.math.BigDecimal;
import java.util.Map;

/**
 * What create and update share, so one validator checks both.
 */
public interface PackageFields {

    String name();

    String description();

    BigDecimal price();

    Integer advancePercent();

    // Category field key -> value as text, e.g. "coverage_hours" -> "8"
    Map<String, String> attributes();
}
