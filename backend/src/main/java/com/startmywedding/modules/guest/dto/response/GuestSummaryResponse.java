package com.startmywedding.modules.guest.dto.response;

// households counts real households only; friends and others are counted on their own (SMW-159).
// peopleComing equals accepted for now; it stays separate so plus-ones can be added later.
public record GuestSummaryResponse(
        long totalGuests,
        long accepted,
        long declined,
        long maybe,
        long pending,
        long peopleComing,
        long households,
        long friends,
        long others,
        // Null until the couple enters it
        Integer totalChairs) {
}
