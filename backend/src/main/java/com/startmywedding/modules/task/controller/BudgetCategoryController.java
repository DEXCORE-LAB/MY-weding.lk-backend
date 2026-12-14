package com.startmywedding.modules.task.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.task.dto.request.BudgetCategoryCreateRequest;
import com.startmywedding.modules.task.dto.request.BudgetCategoryUpdateRequest;
import com.startmywedding.modules.task.dto.response.BudgetCategoryResponse;
import com.startmywedding.modules.task.service.BudgetCategoryService;
import com.startmywedding.modules.task.service.PlanningSetupService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The couple's budget categories (SMW-107). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 * Every method creates the defaults first, outside any transaction.
 */
@Tag(name = "Couple: budget categories", description = "The couple's budget categories (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/budget/categories")
public class BudgetCategoryController {

    private final PlanningSetupService planningSetupService;
    private final BudgetCategoryService categoryService;

    public BudgetCategoryController(PlanningSetupService planningSetupService, BudgetCategoryService categoryService) {
        this.planningSetupService = planningSetupService;
        this.categoryService = categoryService;
    }

    @Operation(summary = "The couple's budget categories, by display order then id",
            description = "The first call creates the 13 default categories and 25 default tasks.")
    @ApiResponse(responseCode = "200", description = "All categories")
    @GetMapping
    public List<BudgetCategoryResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return categoryService.list(user.id());
    }

    @Operation(summary = "Add a budget category",
            description = "Name is trimmed. plannedAmount left out is 0; displayOrder left out puts it at the end.")
    @ApiResponse(responseCode = "201", description = "Category created")
    @ApiResponse(responseCode = "400", description = "fieldErrors",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code BUDGET_CATEGORY_NAME_TAKEN",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BudgetCategoryResponse create(@Valid @RequestBody BudgetCategoryCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return categoryService.create(user.id(), request);
    }

    @Operation(summary = "Edit a budget category",
            description = "Name and plannedAmount are required; displayOrder left out keeps its place. "
                    + "Its own name in another case is fine.")
    @ApiResponse(responseCode = "200", description = "Category updated")
    @ApiResponse(responseCode = "400", description = "fieldErrors",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such category for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code BUDGET_CATEGORY_NAME_TAKEN",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public BudgetCategoryResponse update(@PathVariable("id") Long id,
            @Valid @RequestBody BudgetCategoryUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return categoryService.update(user.id(), id, request);
    }

    @Operation(summary = "Delete a budget category",
            description = "Not while it has expenses. Its tasks stay and become uncategorised.")
    @ApiResponse(responseCode = "204", description = "Category deleted")
    @ApiResponse(responseCode = "400", description = "code CATEGORY_HAS_EXPENSES",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such category for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        categoryService.delete(user.id(), id);
    }
}
