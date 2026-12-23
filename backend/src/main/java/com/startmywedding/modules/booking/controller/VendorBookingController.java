package com.startmywedding.modules.booking.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.booking.dto.response.VendorBookingResponse;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.booking.service.VendorBookingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Booking requests for the logged-in vendor (SMW-133). SecurityConfig lets only VENDOR into /api/v1/vendor/**;
 * the service also needs the vendor to be APPROVED.
 */
@Tag(name = "Vendor: bookings", description = "Booking requests for the logged-in vendor (approved VENDOR only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a vendor, or code VENDOR_NOT_APPROVED",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/vendor/bookings")
public class VendorBookingController {

    private final VendorBookingService bookingService;

    public VendorBookingController(VendorBookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Operation(summary = "My booking requests, newest first",
            description = "status is optional and can repeat, e.g. status=REJECTED&status=CANCELLED&status=COMPLETED. "
                    + "No status = every status.")
    @ApiResponse(responseCode = "200", description = "One page of bookings")
    @ApiResponse(responseCode = "400", description = "Bad status, page or size",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public PageResponse<VendorBookingResponse> list(
            @Parameter(description = "Booking status; repeat for more than one")
            @RequestParam(name = "status", required = false) List<BookingStatus> status,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.list(user.id(), status, page, size);
    }

    @Operation(summary = "One of my booking requests")
    @ApiResponse(responseCode = "200", description = "The booking")
    @ApiResponse(responseCode = "404", description = "Booking not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public VendorBookingResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.get(user.id(), id);
    }

    @Operation(summary = "Accept a pending request",
            description = "It doesn't block the date: the booking is confirmed only when the couple pays the "
                    + "booking fee (later). Not possible after the wedding date.")
    @ApiResponse(responseCode = "200", description = "Booking accepted")
    @ApiResponse(responseCode = "400", description = "code WEDDING_DATE_PASSED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Booking not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code BOOKING_STATUS_CHANGE_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/accept")
    public VendorBookingResponse accept(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.accept(user.id(), id);
    }

    @Operation(summary = "Reject a pending request", description = "The couple's task is free again.")
    @ApiResponse(responseCode = "200", description = "Booking rejected")
    @ApiResponse(responseCode = "404", description = "Booking not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code BOOKING_STATUS_CHANGE_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/reject")
    public VendorBookingResponse reject(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.reject(user.id(), id);
    }

    @Operation(summary = "Cancel a pending or accepted booking",
            description = "Free before payment. The couple's task is free again.")
    @ApiResponse(responseCode = "200", description = "Booking cancelled (cancelledBy VENDOR)")
    @ApiResponse(responseCode = "404", description = "Booking not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code BOOKING_STATUS_CHANGE_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/cancel")
    public VendorBookingResponse cancel(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.cancel(user.id(), id);
    }
}
