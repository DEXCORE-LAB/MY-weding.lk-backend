package com.startmywedding.modules.booking.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.booking.repository.BookingRepository;
import com.startmywedding.modules.vendor.service.VendorCouples;

/**
 * Answers the vendor module's questions about a vendor's couples from the booking table (SMW-134).
 */
@Service
@Transactional(readOnly = true)
public class BookingCouplesAdapter implements VendorCouples {

    private final BookingRepository bookingRepository;

    public BookingCouplesAdapter(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }

    @Override
    public boolean hasRequested(Long vendorId, Long coupleUserId) {
        if (vendorId == null || coupleUserId == null) {
            return false;
        }
        return bookingRepository.existsByVendorIdAndCoupleUserId(vendorId, coupleUserId);
    }
}
