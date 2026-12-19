package com.startmywedding.modules.invitation.service;

// Machine-readable ErrorResponse.code values and messages for RSVP links (SMW-113)
public final class InvitationErrorCodes {

    // Couple sets a deadline before today (Asia/Colombo)
    public static final String RSVP_DEADLINE_IN_PAST = "RSVP_DEADLINE_IN_PAST";
    public static final String DEADLINE_IN_PAST_MESSAGE = "The RSVP deadline can't be in the past";

    // No invitation yet, or an unknown or replaced token. Never says which.
    public static final String RSVP_LINK_NOT_FOUND = "RSVP link not found";
    public static final String HOUSEHOLD_NOT_FOUND = "Household not found";

    private InvitationErrorCodes() {
    }
}
