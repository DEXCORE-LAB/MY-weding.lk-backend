package com.startmywedding.modules.vendor.controller;

import java.math.BigDecimal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.vendor.dto.response.VendorDetailResponse;
import com.startmywedding.modules.vendor.dto.response.VendorSummaryResponse;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;

// Public (GET /api/v1/vendors/** is in PublicEndpoints). Only APPROVED vendors are ever returned.
@Tag(name = "Vendors", description = "Public vendor directory and vendor pages")
@RestController
@RequestMapping("/api/v1/vendors")
public class VendorController {

    private final VendorQueryService vendorQueryService;

    public VendorController(VendorQueryService vendorQueryService) {
        this.vendorQueryService = vendorQueryService;
    }

    // Spring validates the @Min/@Max/@PositiveOrZero params itself; failures become 400 with fieldErrors.
    @Operation(summary = "Approved vendors, sorted by business name",
            description = "minPrice and maxPrice filter on the starting price (lowest public, published package). "
                    + "Vendors without such a package are left out when either is set.")
    @GetMapping
    public PageResponse<VendorSummaryResponse> listVendors(
            @Parameter(description = "Category code from /api/v1/categories, e.g. PHOTOGRAPHER")
            @RequestParam(name = "category", required = false) String category,
            @Parameter(description = "District code, e.g. NUWARA_ELIYA")
            @RequestParam(name = "district", required = false) District district,
            @Parameter(description = "Lowest starting price in LKR (inclusive)")
            @RequestParam(name = "minPrice", required = false) @PositiveOrZero BigDecimal minPrice,
            @Parameter(description = "Highest starting price in LKR (inclusive)")
            @RequestParam(name = "maxPrice", required = false) @PositiveOrZero BigDecimal maxPrice,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "12") @Min(1) @Max(50) int size) {
        return vendorQueryService.listVendors(category, district, minPrice, maxPrice, page, size);
    }

    @Operation(summary = "An approved vendor with its public, published packages")
    @GetMapping("/{id}")
    public VendorDetailResponse getVendor(@PathVariable("id") Long id) {
        return vendorQueryService.getVendor(id);
    }
}
