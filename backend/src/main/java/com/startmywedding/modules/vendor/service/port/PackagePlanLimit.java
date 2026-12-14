package com.startmywedding.modules.vendor.service.port;

/**
 * How many public packages a vendor may have (Free 3 / Pro 6). The plan belongs to the subscription module,
 * which will replace today's adapter.
 */
public interface PackagePlanLimit {

    int maxPublicPackages(Long vendorId);
}
