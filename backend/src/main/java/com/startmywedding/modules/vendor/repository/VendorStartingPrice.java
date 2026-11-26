package com.startmywedding.modules.vendor.repository;

import java.math.BigDecimal;

/**
 * Lowest public, published package price of one vendor.
 */
public interface VendorStartingPrice {

    Long getVendorId();

    BigDecimal getStartingPrice();
}
