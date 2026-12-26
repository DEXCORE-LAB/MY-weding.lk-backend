package com.startmywedding.modules.booking.dto.response;

import java.time.LocalDate;

import com.startmywedding.modules.user.dto.CoupleNames;

/**
 * A couple who sent the vendor a booking request, for the private package form (SMW-134).
 * weddingDate is the one on the couple's latest request. coupleNames is null if the couple's account is gone;
 * its names are null for accounts made before SMW-94. No email or phone.
 */
public record BookingCoupleResponse(
        Long coupleUserId,
        CoupleNames coupleNames,
        LocalDate weddingDate) {
}
