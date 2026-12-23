package com.startmywedding.modules.booking.mapper;

import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.entity.Booking;

public final class BookingMapper {

    private BookingMapper() {
    }

    // requestedAt is the row's createdAt
    public static BookingResponse toResponse(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getStatus(),
                booking.getTaskId(),
                booking.getPackageId(),
                booking.getPackageName(),
                booking.getPackageDescription(),
                booking.getPrice(),
                booking.getBookingFeePercent(),
                booking.getBookingFee(),
                booking.getVendorId(),
                booking.getVendorBusinessName(),
                booking.getCategoryCode(),
                booking.getWeddingDate(),
                booking.getCancelledBy(),
                booking.getCreatedAt(),
                booking.getRespondedAt(),
                booking.getCancelledAt(),
                booking.getUpdatedAt());
    }
}
