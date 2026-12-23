package com.startmywedding.modules.booking.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;

/**
 * A booking as the couple sees it. Package, price, fee, vendor and date are the copies made at request time.
 * taskId is null when the task was deleted later.
 */
public record BookingResponse(
        Long id,
        BookingStatus status,
        Long taskId,
        Long packageId,
        String packageName,
        String packageDescription,
        BigDecimal price,
        Integer bookingFeePercent,
        BigDecimal bookingFee,
        Long vendorId,
        String vendorBusinessName,
        String categoryCode,
        LocalDate weddingDate,
        BookingParty cancelledBy,
        Instant requestedAt,
        Instant respondedAt,
        Instant cancelledAt,
        Instant updatedAt) {
}
