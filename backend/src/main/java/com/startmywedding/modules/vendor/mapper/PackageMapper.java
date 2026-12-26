package com.startmywedding.modules.vendor.mapper;

import java.util.List;

import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.vendor.dto.response.PackageAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.PackageWithVendorResponse;
import com.startmywedding.modules.vendor.dto.response.VendorPackageResponse;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;

/**
 * Package DTOs of the packages API (SMW-109). Call inside a transaction: attributes are lazy.
 */
public final class PackageMapper {

    private PackageMapper() {
    }

    // values must already be this package's, in attribute display order
    public static List<PackageAttributeResponse> toAttributes(List<PackageAttributeValue> values) {
        return values.stream()
                .map(v -> {
                    CategoryAttribute a = v.getAttribute();
                    return new PackageAttributeResponse(a.getAttrKey(), a.getLabel(), a.getDataType(), a.getUnit(),
                            v.getAttrValue());
                })
                .toList();
    }

    // coupleNames only for private packages (SMW-134), else null
    public static VendorPackageResponse toVendorPackage(VendorPackage pkg, List<PackageAttributeValue> values,
            Integer editsLeftThisMonth, CoupleNames coupleNames) {
        return new VendorPackageResponse(pkg.getId(), pkg.getName(), pkg.getDescription(), pkg.getPrice(),
                pkg.getAdvancePercent(), pkg.getVisibility(), pkg.getCustomForCoupleId(), coupleNames,
                pkg.getStatus(),
                pkg.isLocked(), pkg.getDisplayOrder(), editsLeftThisMonth, toAttributes(values),
                pkg.getCreatedAt(), pkg.getUpdatedAt());
    }

    // For couples and visitors. Vendor and category should be fetched with the package.
    public static PackageWithVendorResponse toPackageWithVendor(VendorPackage pkg,
            List<PackageAttributeValue> values) {
        Vendor vendor = pkg.getVendor();
        return new PackageWithVendorResponse(pkg.getId(), vendor.getId(), vendor.getBusinessName(),
                vendor.getCategory().getCode(), pkg.getName(), pkg.getDescription(), pkg.getPrice(),
                pkg.getAdvancePercent(), pkg.getVisibility() == PackageVisibility.PRIVATE, toAttributes(values));
    }
}
