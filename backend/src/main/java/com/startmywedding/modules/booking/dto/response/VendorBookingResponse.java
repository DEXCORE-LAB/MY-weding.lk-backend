package com.startmywedding.modules.booking.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.user.dto.CoupleNames;

/**
 * A booking as the vendor sees it: the copies made at request time and the couple's names.
 * No couple email, phone or task id. coupleNames is null if the couple's account is gone.
 */
public record VendorBookingResponse(
        Long id,
        BookingStatus status,
        Long packageId,
        String packageName,
        String packageDescription,
        BigDecimal price,
        Integer bookingFeePercent,
        BigDecimal bookingFee,
        String categoryCode,
        LocalDate weddingDate,
        CoupleNames coupleNames,
        BookingParty cancelledBy,
        Instant requestedAt,
        Instant respondedAt,
        Instant cancelledAt,
        Instant updatedAt) {
}
