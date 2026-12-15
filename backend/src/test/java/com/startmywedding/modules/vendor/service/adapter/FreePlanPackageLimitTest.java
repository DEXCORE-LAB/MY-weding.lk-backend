package com.startmywedding.modules.vendor.service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FreePlanPackageLimitTest {

    @Test
    void everyVendorGetsThree() {
        FreePlanPackageLimit limit = new FreePlanPackageLimit();

        assertThat(limit.maxPublicPackages(1L)).isEqualTo(3);
        assertThat(limit.maxPublicPackages(999L)).isEqualTo(3);
    }
}
