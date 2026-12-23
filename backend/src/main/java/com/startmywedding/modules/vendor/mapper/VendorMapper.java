package com.startmywedding.modules.vendor.mapper;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

import com.startmywedding.modules.vendor.dto.response.CategoryAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.CategoryResponse;
import com.startmywedding.modules.vendor.dto.response.CategorySummary;
import com.startmywedding.modules.vendor.dto.response.PackageAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.PackageResponse;
import com.startmywedding.modules.vendor.dto.response.VendorDetailResponse;
import com.startmywedding.modules.vendor.dto.response.VendorMeResponse;
import com.startmywedding.modules.vendor.dto.response.VendorSummaryResponse;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;

/**
 * Entity to DTO mapping for the vendor module. Call it inside a transaction (lazy links).
 */
public final class VendorMapper {

    static final int SHORT_DESCRIPTION_LENGTH = 140;
    private static final String ELLIPSIS = "…";

    private VendorMapper() {
    }

    public static CategorySummary toCategorySummary(VendorCategory category) {
        return new CategorySummary(category.getId(), category.getCode(), category.getName());
    }

    // attributes must already be this category's, in display order
    public static CategoryResponse toCategoryResponse(VendorCategory category, List<CategoryAttribute> attributes) {
        List<CategoryAttributeResponse> fields = attributes.stream()
                .map(a -> new CategoryAttributeResponse(a.getAttrKey(), a.getLabel(), a.getDataType(), a.getUnit(),
                        a.isRequired()))
                .toList();
        return new CategoryResponse(category.getId(), category.getCode(), category.getName(),
                category.getDescription(), fields);
    }

    public static VendorSummaryResponse toSummary(Vendor vendor, BigDecimal startingPrice) {
        return new VendorSummaryResponse(
                vendor.getId(),
                vendor.getBusinessName(),
                toCategorySummary(vendor.getCategory()),
                vendor.getDistrict(),
                shortDescription(vendor.getDescription()),
                startingPrice,
                null,
                isVerified(vendor),
                null,
                0);
    }

    // packages are the public, published ones, so the lowest price among them is the starting price
    public static VendorDetailResponse toDetail(Vendor vendor, List<PackageResponse> packages) {
        BigDecimal startingPrice = packages.stream()
                .map(PackageResponse::price)
                .min(Comparator.naturalOrder())
                .orElse(null);
        return new VendorDetailResponse(
                vendor.getId(),
                vendor.getBusinessName(),
                toCategorySummary(vendor.getCategory()),
                vendor.getDistrict(),
                vendor.getDescription(),
                vendor.getAddress(),
                vendor.getLatitude(),
                vendor.getLongitude(),
                vendor.getPhone(),
                vendor.getEmail(),
                vendor.getWebsiteUrl(),
                vendor.getFacebookUrl(),
                vendor.getInstagramUrl(),
                startingPrice,
                isVerified(vendor),
                null,
                0,
                packages);
    }

    // The vendor's own profile (GET/PUT /vendor/me)
    public static VendorMeResponse toMe(Vendor vendor) {
        return new VendorMeResponse(
                vendor.getId(),
                vendor.getBusinessName(),
                vendor.getDistrict(),
                toCategorySummary(vendor.getCategory()),
                vendor.getDescription(),
                vendor.getPhone(),
                vendor.getEmail(),
                vendor.getAddress(),
                vendor.getWebsiteUrl(),
                vendor.getFacebookUrl(),
                vendor.getInstagramUrl(),
                isVerified(vendor));
    }

    // Badge only for APPROVED vendors with a PDF proof; queries already filter APPROVED, this is a second check
    public static boolean isVerified(Vendor vendor) {
        return vendor.getStatus() == VendorStatus.APPROVED && vendor.isVerifiedDocument();
    }

    // values must already be this package's, in attribute display order
    public static PackageResponse toPackage(VendorPackage pkg, List<PackageAttributeValue> values) {
        List<PackageAttributeResponse> attributes = values.stream()
                .map(v -> {
                    CategoryAttribute a = v.getAttribute();
                    return new PackageAttributeResponse(a.getAttrKey(), a.getLabel(), a.getDataType(), a.getUnit(),
                            v.getAttrValue());
                })
                .toList();
        return new PackageResponse(pkg.getId(), pkg.getName(), pkg.getDescription(), pkg.getPrice(),
                pkg.getAdvancePercent(), attributes);
    }

    // About 140 characters, cut at a word boundary, with "…" when shortened.
    public static String shortDescription(String description) {
        if (description == null) {
            return null;
        }
        String text = description.strip().replaceAll("\\s+", " ");
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() <= SHORT_DESCRIPTION_LENGTH) {
            return text;
        }
        String cut = text.substring(0, SHORT_DESCRIPTION_LENGTH);
        int lastSpace = cut.lastIndexOf(' ');
        // Don't leave half a word, unless the first word alone is too long
        if (text.charAt(SHORT_DESCRIPTION_LENGTH) != ' ' && lastSpace > 0) {
            cut = cut.substring(0, lastSpace);
        }
        return cut.replaceAll("[\\s,.;:!?-]+$", "") + ELLIPSIS;
    }
}
