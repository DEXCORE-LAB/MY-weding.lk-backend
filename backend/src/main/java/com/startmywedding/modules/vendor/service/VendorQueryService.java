package com.startmywedding.modules.vendor.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.vendor.dto.response.CategoryResponse;
import com.startmywedding.modules.vendor.dto.response.PackageResponse;
import com.startmywedding.modules.vendor.dto.response.VendorDetailResponse;
import com.startmywedding.modules.vendor.dto.response.VendorMeResponse;
import com.startmywedding.modules.vendor.dto.response.VendorSummaryResponse;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.mapper.VendorMapper;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.repository.VendorStartingPrice;

/**
 * Read side of the vendor module: categories, the vendor directory, vendor pages and the vendor's own profile.
 * Everything is mapped to DTOs inside the transaction, so lazy links still work.
 */
@Service
@Transactional(readOnly = true)
public class VendorQueryService {

    public static final String VENDOR_NOT_FOUND = "Vendor not found";

    // Name first, id breaks ties so paging is stable
    private static final Sort DIRECTORY_SORT = Sort.by("businessName").and(Sort.by("id"));

    private final VendorCategoryRepository categoryRepository;
    private final CategoryAttributeRepository attributeRepository;
    private final VendorRepository vendorRepository;
    private final VendorPackageRepository packageRepository;
    private final PackageAttributeValueRepository valueRepository;

    public VendorQueryService(VendorCategoryRepository categoryRepository,
            CategoryAttributeRepository attributeRepository,
            VendorRepository vendorRepository,
            VendorPackageRepository packageRepository,
            PackageAttributeValueRepository valueRepository) {
        this.categoryRepository = categoryRepository;
        this.attributeRepository = attributeRepository;
        this.vendorRepository = vendorRepository;
        this.packageRepository = packageRepository;
        this.valueRepository = valueRepository;
    }

    // Active categories with their fields, in display order. Two queries in total.
    public List<CategoryResponse> listCategories() {
        List<VendorCategory> categories = categoryRepository.findByActiveTrueOrderByDisplayOrderAsc();
        if (categories.isEmpty()) {
            return List.of();
        }
        List<Long> ids = categories.stream().map(VendorCategory::getId).toList();
        Map<Long, List<CategoryAttribute>> attributesByCategory = attributeRepository
                .findByCategoryIdInOrderByDisplayOrderAsc(ids).stream()
                .collect(Collectors.groupingBy(a -> a.getCategory().getId()));

        return categories.stream()
                .map(c -> VendorMapper.toCategoryResponse(c, attributesByCategory.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    // page/size limits and non-negative prices are checked by the controller.
    public PageResponse<VendorSummaryResponse> listVendors(String categoryCode, District district,
            BigDecimal minPrice, BigDecimal maxPrice, int page, int size) {
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new BadRequestException("minPrice must not be greater than maxPrice");
        }
        // ?category= with no value means no filter
        String code = categoryCode == null || categoryCode.isBlank() ? null : categoryCode.strip();

        Page<Vendor> vendors = vendorRepository.findApproved(code, district, minPrice, maxPrice,
                PageRequest.of(page, size, DIRECTORY_SORT));

        List<Long> ids = vendors.getContent().stream().map(Vendor::getId).toList();
        Map<Long, BigDecimal> startingPrices = ids.isEmpty() ? Map.of()
                : packageRepository.findStartingPrices(ids).stream()
                        .collect(Collectors.toMap(VendorStartingPrice::getVendorId,
                                VendorStartingPrice::getStartingPrice));

        return PageResponse.from(vendors.map(v -> VendorMapper.toSummary(v, startingPrices.get(v.getId()))));
    }

    // Only APPROVED vendors; their public, published packages in display order.
    public VendorDetailResponse getVendor(Long id) {
        Vendor vendor = vendorRepository.findApprovedById(id)
                .orElseThrow(() -> new ResourceNotFoundException(VENDOR_NOT_FOUND));

        List<VendorPackage> packages = packageRepository.findPublicPublishedByVendorId(vendor.getId());
        List<Long> packageIds = packages.stream().map(VendorPackage::getId).toList();
        Map<Long, List<PackageAttributeValue>> valuesByPackage = packageIds.isEmpty() ? Map.of()
                : valueRepository.findByPackageIds(packageIds).stream()
                        .collect(Collectors.groupingBy(v -> v.getVendorPackage().getId()));

        List<PackageResponse> packageResponses = packages.stream()
                .map(p -> VendorMapper.toPackage(p, valuesByPackage.getOrDefault(p.getId(), List.of())))
                .toList();
        return VendorMapper.toDetail(vendor, packageResponses);
    }

    // Business name of the vendor owned by this user, any status; empty if they have no vendor profile.
    public Optional<String> findBusinessNameByUserId(Long userId) {
        return vendorRepository.findByUserId(userId).map(Vendor::getBusinessName);
    }

    // The logged-in vendor's own profile; 403 like the package endpoints unless APPROVED
    public VendorMeResponse getMine(Long userId) {
        Vendor vendor = vendorRepository.findByUserId(userId)
                .filter(v -> v.getStatus() == VendorStatus.APPROVED)
                .orElseThrow(() -> new ForbiddenException(PackageErrorCodes.NOT_APPROVED_MESSAGE,
                        PackageErrorCodes.VENDOR_NOT_APPROVED));
        // No active check on purpose: the vendor's category can't change, so show it as is
        return VendorMapper.toMe(vendor);
    }

    /**
     * For other modules (booking, SMW-133): the logged-in vendor's id, or 403 VENDOR_NOT_APPROVED like getMine.
     */
    public Long getApprovedVendorId(Long userId) {
        return vendorRepository.findByUserId(userId)
                .filter(v -> v.getStatus() == VendorStatus.APPROVED)
                .map(Vendor::getId)
                .orElseThrow(() -> new ForbiddenException(PackageErrorCodes.NOT_APPROVED_MESSAGE,
                        PackageErrorCodes.VENDOR_NOT_APPROVED));
    }
}
