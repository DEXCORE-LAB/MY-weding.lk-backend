package com.startmywedding.modules.vendor.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.modules.vendor.dto.response.CategoryResponse;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

// Public (GET /api/v1/categories/** is in PublicEndpoints).
@Tag(name = "Categories", description = "Vendor categories and the package fields each one uses")
@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final VendorQueryService vendorQueryService;

    public CategoryController(VendorQueryService vendorQueryService) {
        this.vendorQueryService = vendorQueryService;
    }

    @Operation(summary = "Active categories with their package fields, in display order")
    @GetMapping
    public List<CategoryResponse> listCategories() {
        return vendorQueryService.listCategories();
    }
}
