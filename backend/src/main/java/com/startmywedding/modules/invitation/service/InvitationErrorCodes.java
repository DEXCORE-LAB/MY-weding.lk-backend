package com.startmywedding.modules.invitation.service;

// Machine-readable ErrorResponse.code values and messages for RSVP links (SMW-113)
public final class InvitationErrorCodes {

    // Couple sets a deadline before today (Asia/Colombo)
    public static final String RSVP_DEADLINE_IN_PAST = "RSVP_DEADLINE_IN_PAST";
    public static final String DEADLINE_IN_PAST_MESSAGE = "The RSVP deadline can't be in the past";

    // Answering after the deadline (end of that day, Asia/Colombo)
    public static final String RSVP_CLOSED = "RSVP_CLOSED";
    public static final String CLOSED_MESSAGE = "RSVP is closed, please contact the couple";

    // A guestId that isn't in this household
    public static final String RSVP_UNKNOWN_GUEST = "RSVP_UNKNOWN_GUEST";
    public static final String UNKNOWN_GUEST_MESSAGE = "One of the answers is for a guest who isn't on this invitation";

    // Not every guest answered exactly once
    public static final String RSVP_ANSWERS_INCOMPLETE = "RSVP_ANSWERS_INCOMPLETE";
    public static final String ANSWERS_INCOMPLETE_MESSAGE = "Answer once for every guest on this invitation";

    // No invitation yet, or an unknown or replaced token. Never says which.
    public static final String RSVP_LINK_NOT_FOUND = "RSVP link not found";
    public static final String HOUSEHOLD_NOT_FOUND = "Household not found";

    private InvitationErrorCodes() {
    }
}
