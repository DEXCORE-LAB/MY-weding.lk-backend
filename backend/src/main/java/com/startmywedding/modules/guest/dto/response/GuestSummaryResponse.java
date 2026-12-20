package com.startmywedding.modules.guest.dto.response;

// peopleComing equals accepted for now; it stays separate so plus-ones can be added later.
public record GuestSummaryResponse(
        long totalGuests,
        long accepted,
        long declined,
        long maybe,
        long pending,
        long peopleComing,
        long households) {
}
