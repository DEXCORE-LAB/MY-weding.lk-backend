package com.startmywedding.modules.task.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.task.dto.request.ExpenseRequest;
import com.startmywedding.modules.task.dto.response.ExpenseResponse;
import com.startmywedding.modules.task.service.ExpenseService;
import com.startmywedding.modules.task.service.PlanningSetupService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * The couple's expenses (SMW-107): costs that aren't on a vendor task. COUPLE only.
 * Every method creates the defaults first, outside any transaction.
 */
@Tag(name = "Couple: expenses", description = "The couple's expenses (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/budget/expenses")
public class ExpenseController {

    private final PlanningSetupService planningSetupService;
    private final ExpenseService expenseService;

    public ExpenseController(PlanningSetupService planningSetupService, ExpenseService expenseService) {
        this.planningSetupService = planningSetupService;
        this.expenseService = expenseService;
    }

    // Spring checks the @Min/@Max params itself; failures become 400 with fieldErrors
    @Operation(summary = "The couple's expenses, newest first",
            description = "By paid date (undated ones last), then newest added.")
    @ApiResponse(responseCode = "200", description = "One page of expenses")
    @ApiResponse(responseCode = "400", description = "Bad page, size or categoryId",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "categoryId isn't one of the couple's categories",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public PageResponse<ExpenseResponse> list(
            @Parameter(description = "Only this budget category's expenses; leave out for all")
            @RequestParam(name = "categoryId", required = false) Long categoryId,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return expenseService.list(user.id(), categoryId, page, size);
    }

    @Operation(summary = "One of the couple's expenses")
    @ApiResponse(responseCode = "200", description = "The expense")
    @ApiResponse(responseCode = "404", description = "No such expense for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public ExpenseResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return expenseService.get(user.id(), id);
    }

    @Operation(summary = "Add an expense", description = "Only for costs that aren't on a vendor task.")
    @ApiResponse(responseCode = "201", description = "Expense added")
    @ApiResponse(responseCode = "400", description = "fieldErrors",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Budget category not found for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse create(@Valid @RequestBody ExpenseRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return expenseService.create(user.id(), request);
    }

    @Operation(summary = "Edit an expense", description = "Replaces every field: paidOn or note left out are cleared.")
    @ApiResponse(responseCode = "200", description = "Expense updated")
    @ApiResponse(responseCode = "400", description = "fieldErrors",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Expense or budget category not found for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public ExpenseResponse update(@PathVariable("id") Long id, @Valid @RequestBody ExpenseRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return expenseService.update(user.id(), id, request);
    }

    @Operation(summary = "Delete an expense")
    @ApiResponse(responseCode = "204", description = "Expense deleted")
    @ApiResponse(responseCode = "404", description = "No such expense for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        expenseService.delete(user.id(), id);
    }
}
