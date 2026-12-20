package com.startmywedding.modules.invitation.dto.response;

import java.time.LocalDate;
import java.util.List;

import com.startmywedding.modules.guest.entity.RsvpStatus;

// Only what the guest needs: no wedding date or venue, no phones, emails or tables.
public record RsvpResponse(
        String householdName,
        List<Guest> guests,
        String message,
        LocalDate deadline,
        boolean open) {

    public record Guest(Long id, String fullName, RsvpStatus rsvpStatus) {
    }
}
