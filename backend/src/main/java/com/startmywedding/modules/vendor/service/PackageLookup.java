package com.startmywedding.modules.vendor.service;

import java.util.Optional;

/**
 * Read-only package lookup for other modules (e.g. task). Use this, never vendor repositories or entities.
 */
public interface PackageLookup {

    /**
     * Empty if the package doesn't exist, or it is private and made for another couple.
     * Deleted, unpublished and not-approved-vendor packages are still returned, with their flags set.
     */
    Optional<PackageForTask> findForTask(Long packageId, Long coupleUserId);
}
