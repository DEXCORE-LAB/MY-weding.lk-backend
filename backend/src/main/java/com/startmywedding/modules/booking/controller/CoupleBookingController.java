package com.startmywedding.modules.booking.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.booking.dto.request.BookingRequest;
import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.service.CoupleBookingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The logged-in couple's booking requests (SMW-133). SecurityConfig lets only COUPLE into /api/v1/couple/**.
 */
@Tag(name = "Couple: bookings", description = "The logged-in couple's booking requests (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/bookings")
public class CoupleBookingController {

    private final CoupleBookingService bookingService;

    public CoupleBookingController(CoupleBookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Operation(summary = "Send a booking request for a package from one of my tasks",
            description = "Needs a wedding date (today or later, Sri Lanka). The task must be NO_VENDOR and the "
                    + "package published, visible to me and in the task's vendor category. The booking keeps a copy "
                    + "of the package, price, booking fee, vendor and date. The task moves to AWAITING_VENDOR.")
    @ApiResponse(responseCode = "201", description = "Request sent (PENDING)")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code WEDDING_DATE_REQUIRED, "
            + "WEDDING_DATE_PASSED, TASK_PACKAGE_CHANGE_NOT_ALLOWED, PACKAGE_NOT_AVAILABLE or PACKAGE_CATEGORY_MISMATCH",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Task not found or Package not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code PACKAGE_ALREADY_ON_TASK",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse request(@Valid @RequestBody BookingRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.request(user.id(), request.taskId(), request.packageId());
    }

    @Operation(summary = "My bookings, newest first", description = "Every status. Match them to tasks by taskId.")
    @ApiResponse(responseCode = "200", description = "All my bookings")
    @GetMapping
    public List<BookingResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.list(user.id());
    }

    @Operation(summary = "One of my bookings")
    @ApiResponse(responseCode = "200", description = "The booking")
    @ApiResponse(responseCode = "404", description = "Booking not found (also another couple's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public BookingResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.get(user.id(), id);
    }

    @Operation(summary = "Cancel my booking request",
            description = "Free before payment: PENDING or ACCEPTED only. The task goes back to NO_VENDOR.")
    @ApiResponse(responseCode = "200", description = "Booking cancelled (cancelledBy COUPLE)")
    @ApiResponse(responseCode = "404", description = "Booking not found (also another couple's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code BOOKING_STATUS_CHANGE_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return bookingService.cancel(user.id(), id);
    }
}
