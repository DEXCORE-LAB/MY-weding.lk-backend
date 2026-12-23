package com.startmywedding.modules.support.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.startmywedding.modules.support.dto.request.CreateTicketRequest;
import com.startmywedding.modules.support.dto.request.SupportMessageRequest;
import com.startmywedding.modules.support.dto.response.TicketDetailResponse;
import com.startmywedding.modules.support.dto.response.TicketSummaryResponse;
import com.startmywedding.modules.support.service.SupportTicketService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// SecurityConfig asks for a login here; @PreAuthorize adds the role check (admins get 403)
@Tag(name = "Support tickets", description = "The user's own support tickets (COUPLE and VENDOR only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@PreAuthorize("hasAnyRole('COUPLE', 'VENDOR')")
@RestController
@RequestMapping("/api/v1/support/tickets")
public class SupportTicketController {

    private final SupportTicketService ticketService;

    public SupportTicketController(SupportTicketService ticketService) {
        this.ticketService = ticketService;
    }

    @Operation(summary = "Open a ticket with its first message")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TicketDetailResponse create(@Valid @RequestBody CreateTicketRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ticketService.create(user.id(), request);
    }

    @Operation(summary = "My tickets, latest activity first")
    @GetMapping
    public PageResponse<TicketSummaryResponse> list(
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "10") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ticketService.list(user.id(), page, size);
    }

    @Operation(summary = "One of my tickets with its messages. 404 if it isn't mine")
    @GetMapping("/{id}")
    public TicketDetailResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return ticketService.get(user.id(), id);
    }

    @Operation(summary = "Add a message; the status becomes OPEN. 409 SUPPORT_TICKET_CLOSED when closed")
    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketDetailResponse addMessage(@PathVariable("id") Long id,
            @Valid @RequestBody SupportMessageRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ticketService.addMessage(user.id(), id, request.message());
    }

    @Operation(summary = "Close my ticket for good. Closing it again changes nothing")
    @PostMapping("/{id}/close")
    public TicketDetailResponse close(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return ticketService.close(user.id(), id);
    }
}
