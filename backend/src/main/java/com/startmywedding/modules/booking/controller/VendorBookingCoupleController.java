package com.startmywedding.modules.booking.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.booking.dto.response.BookingCoupleResponse;
import com.startmywedding.modules.booking.service.VendorBookingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Couples the logged-in vendor can make a private package for (SMW-134). SecurityConfig lets only VENDOR into
 * /api/v1/vendor/**; the service also needs the vendor to be APPROVED.
 */
@Tag(name = "Vendor: bookings", description = "Booking requests for the logged-in vendor (approved VENDOR only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
public class VendorBookingCoupleController {

    private final VendorBookingService bookingService;

    public VendorBookingCoupleController(VendorBookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Operation(summary = "Couples who sent me a booking request",
            description = "Any status, each couple once, newest request first. weddingDate is from the couple's "
                    + "latest request. coupleNames is null if the account is gone; its names are null for old "
                    + "accounts. No email or phone. Used to choose the couple of a private package.")
    @ApiResponse(responseCode = "200", description = "The couples, can be empty")
    @ApiResponse(responseCode = "401", description = "Not logged in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Not a vendor, or code VENDOR_NOT_APPROVED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/api/v1/vendor/booking-couples")
    public List<BookingCoupleResponse> listCouples(@AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.listCouples(user.id());
    }
}
