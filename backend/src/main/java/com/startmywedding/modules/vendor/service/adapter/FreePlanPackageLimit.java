package com.startmywedding.modules.vendor.service.adapter;

import org.springframework.stereotype.Component;

import com.startmywedding.modules.vendor.service.port.PackagePlanLimit;

/**
 * Everyone is on the Free plan until the subscription module exists (LP, 14 Dec). Replace this then.
 */
@Component
public class FreePlanPackageLimit implements PackagePlanLimit {

    public static final int FREE_PUBLIC_PACKAGES = 3;

    @Override
    public int maxPublicPackages(Long vendorId) {
        return FREE_PUBLIC_PACKAGES;
    }
}
