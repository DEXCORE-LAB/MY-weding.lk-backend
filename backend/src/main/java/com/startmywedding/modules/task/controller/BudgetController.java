package com.startmywedding.modules.task.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.task.dto.request.BudgetRequest;
import com.startmywedding.modules.task.dto.response.BudgetResponse;
import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse;
import com.startmywedding.modules.task.service.BudgetService;
import com.startmywedding.modules.task.service.BudgetSummaryService;
import com.startmywedding.modules.task.service.PlanningSetupService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The couple's total budget and its summary (SMW-107). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 * Every method creates the defaults first, outside any transaction.
 */
@Tag(name = "Couple: budget", description = "The couple's total budget (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/budget")
public class BudgetController {

    private final PlanningSetupService planningSetupService;
    private final BudgetService budgetService;
    private final BudgetSummaryService budgetSummaryService;

    public BudgetController(PlanningSetupService planningSetupService, BudgetService budgetService,
            BudgetSummaryService budgetSummaryService) {
        this.planningSetupService = planningSetupService;
        this.budgetService = budgetService;
        this.budgetSummaryService = budgetSummaryService;
    }

    @Operation(summary = "The couple's total budget", description = "totalBudget is null until the couple sets it.")
    @ApiResponse(responseCode = "200", description = "The total budget")
    @GetMapping
    public BudgetResponse get(@AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return budgetService.get(user.id());
    }

    @Operation(summary = "Set or change the total budget",
            description = "Creates it the first time, then updates it. It can't go back to \"not set\"; 0 is the lowest. "
                    + "Planned category amounts may add up to more than this.")
    @ApiResponse(responseCode = "200", description = "The saved total budget")
    @ApiResponse(responseCode = "400", description = "fieldErrors (missing, below 0 or more than 2 decimals)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping
    public BudgetResponse set(@Valid @RequestBody BudgetRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return budgetService.setTotal(user.id(), request.totalBudget());
    }

    @Operation(summary = "The budget summary",
            description = "spent = all expenses; commitments = package prices (CANCELLED left out) + external "
                    + "vendor prices; remaining = total - spent - commitments; unallocated = total - plannedTotal. "
                    + "remaining and unallocated may be negative: overBudget = remaining < 0, overAllocated = "
                    + "unallocated < 0 (show a warning). Without a total, totalBudget, remaining and unallocated "
                    + "are null and both flags false. Per category: planned, spent, committed and remaining "
                    + "(planned - spent - committed).")
    @ApiResponse(responseCode = "200", description = "The summary, money in LKR with 2 decimals")
    @GetMapping("/summary")
    public BudgetSummaryResponse summary(@AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return budgetSummaryService.summary(user.id());
    }
}
