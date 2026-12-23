package com.startmywedding.modules.support.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.support.dto.request.SupportMessageRequest;
import com.startmywedding.modules.support.dto.response.AdminTicketDetailResponse;
import com.startmywedding.modules.support.dto.response.AdminTicketSummaryResponse;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.service.SupportAdminService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// ADMIN only: SecurityConfig guards /api/v1/admin/** (401 without a login, 403 for other roles)
@Tag(name = "Admin: support tickets", description = "Answer and close support tickets (ADMIN only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/admin/support/tickets")
public class SupportAdminController {

    private final SupportAdminService adminService;

    public SupportAdminController(SupportAdminService adminService) {
        this.adminService = adminService;
    }

    @Operation(summary = "All tickets, latest activity first")
    @GetMapping
    public PageResponse<AdminTicketSummaryResponse> list(
            @Parameter(description = "OPEN, ANSWERED or CLOSED; leave it out for all")
            @RequestParam(name = "status", required = false) SupportTicketStatus status,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.list(status, page, size);
    }

    @Operation(summary = "One ticket with who opened it and its messages")
    @GetMapping("/{id}")
    public AdminTicketDetailResponse get(@PathVariable("id") Long id) {
        return adminService.get(id);
    }

    @Operation(summary = "Reply; the status becomes ANSWERED. 409 SUPPORT_TICKET_CLOSED when closed")
    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTicketDetailResponse reply(@PathVariable("id") Long id,
            @Valid @RequestBody SupportMessageRequest request,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        return adminService.reply(admin.id(), id, request.message());
    }

    @Operation(summary = "Close a ticket for good. Closing it again changes nothing")
    @PostMapping("/{id}/close")
    public AdminTicketDetailResponse close(@PathVariable("id") Long id,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        return adminService.close(admin.id(), id);
    }
}
