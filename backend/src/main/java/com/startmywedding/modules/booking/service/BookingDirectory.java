package com.startmywedding.modules.booking.service;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.booking.repository.BookingRepository;

/**
 * What other modules (gallery, SMW-137) may ask the booking module. Read only.
 */
@Service
@Transactional(readOnly = true)
public class BookingDirectory {

    // Paid or not; a rejected or cancelled booking doesn't count
    private static final Set<BookingStatus> COUNTED = EnumSet.of(BookingStatus.PENDING, BookingStatus.ACCEPTED,
            BookingStatus.CONFIRMED, BookingStatus.COMPLETED);

    private final BookingRepository bookingRepository;

    public BookingDirectory(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }

    public boolean hasBooking(Long coupleUserId) {
        return bookingRepository.existsByCoupleUserIdAndStatusIn(coupleUserId, COUNTED);
    }
}
