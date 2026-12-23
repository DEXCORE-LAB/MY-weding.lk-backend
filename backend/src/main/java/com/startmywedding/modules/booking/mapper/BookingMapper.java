package com.startmywedding.modules.booking.mapper;

import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.dto.response.VendorBookingResponse;
import com.startmywedding.modules.booking.entity.Booking;
import com.startmywedding.modules.user.dto.CoupleNames;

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

    public static VendorBookingResponse toVendorResponse(Booking booking, CoupleNames coupleNames) {
        return new VendorBookingResponse(
                booking.getId(),
                booking.getStatus(),
                booking.getPackageId(),
                booking.getPackageName(),
                booking.getPackageDescription(),
                booking.getPrice(),
                booking.getBookingFeePercent(),
                booking.getBookingFee(),
                booking.getCategoryCode(),
                booking.getWeddingDate(),
                coupleNames,
                booking.getCancelledBy(),
                booking.getCreatedAt(),
                booking.getRespondedAt(),
                booking.getCancelledAt(),
                booking.getUpdatedAt());
    }
}
