package com.startmywedding.modules.vendor.service;

import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.PackageLookupRow;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;

@Service
@Transactional(readOnly = true)
public class PackageLookupService implements PackageLookup {

    private final VendorPackageRepository packageRepository;

    public PackageLookupService(VendorPackageRepository packageRepository) {
        this.packageRepository = packageRepository;
    }

    @Override
    public Optional<PackageForTask> findForTask(Long packageId, Long coupleUserId) {
        if (packageId == null) {
            return Optional.empty();
        }
        return packageRepository.findLookupRow(packageId)
                .filter(row -> visibleTo(row, coupleUserId))
                .map(PackageLookupService::toPackageForTask);
    }

    @Override
    public Optional<PackageForBooking> findForBooking(Long packageId, Long coupleUserId) {
        if (packageId == null) {
            return Optional.empty();
        }
        return packageRepository.findLookupRow(packageId)
                .filter(row -> visibleTo(row, coupleUserId))
                .map(PackageLookupService::toPackageForBooking);
    }

    // Public is fine for anyone; private only for the couple it was made for.
    private static boolean visibleTo(PackageLookupRow row, Long coupleUserId) {
        if (PackageVisibility.PUBLIC.name().equals(row.getVisibility())) {
            return true;
        }
        return coupleUserId != null && Objects.equals(row.getCustomForCoupleId(), coupleUserId);
    }

    private static PackageForTask toPackageForTask(PackageLookupRow row) {
        return new PackageForTask(
                row.getId(),
                row.getVendorId(),
                row.getVendorBusinessName(),
                row.getVendorCategoryCode(),
                row.getName(),
                row.getPrice(),
                PackageStatus.PUBLISHED.name().equals(row.getStatus()),
                row.getDeleted().intValue() == 1,
                VendorStatus.APPROVED.name().equals(row.getVendorStatus()));
    }

    private static PackageForBooking toPackageForBooking(PackageLookupRow row) {
        return new PackageForBooking(
                row.getId(),
                row.getVendorId(),
                row.getVendorBusinessName(),
                row.getVendorCategoryCode(),
                row.getName(),
                row.getDescription(),
                row.getPrice(),
                row.getAdvancePercent().intValue(),
                PackageStatus.PUBLISHED.name().equals(row.getStatus()),
                row.getDeleted().intValue() == 1,
                VendorStatus.APPROVED.name().equals(row.getVendorStatus()));
    }
}
