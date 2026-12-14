package com.startmywedding.modules.vendor.mapper;

import java.util.List;

import com.startmywedding.modules.vendor.dto.response.PackageAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.VendorPackageResponse;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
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

    public static VendorPackageResponse toVendorPackage(VendorPackage pkg, List<PackageAttributeValue> values,
            Integer editsLeftThisMonth) {
        return new VendorPackageResponse(pkg.getId(), pkg.getName(), pkg.getDescription(), pkg.getPrice(),
                pkg.getAdvancePercent(), pkg.getVisibility(), pkg.getCustomForCoupleId(), pkg.getStatus(),
                pkg.isLocked(), pkg.getDisplayOrder(), editsLeftThisMonth, toAttributes(values),
                pkg.getCreatedAt(), pkg.getUpdatedAt());
    }
}
