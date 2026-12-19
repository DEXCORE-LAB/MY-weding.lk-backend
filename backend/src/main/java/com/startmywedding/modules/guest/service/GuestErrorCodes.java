package com.startmywedding.modules.guest.service;

// Machine-readable ErrorResponse.code values and messages for the guest list (SMW-113)
public final class GuestErrorCodes {

    // tableLabel sent while rsvpStatus isn't ACCEPTED
    public static final String GUEST_TABLE_NEEDS_ACCEPTED = "GUEST_TABLE_NEEDS_ACCEPTED";
    public static final String TABLE_NEEDS_ACCEPTED_MESSAGE = "Only guests who accepted can get a table";

    public static final String HOUSEHOLD_NOT_FOUND = "Household not found";
    public static final String GUEST_NOT_FOUND = "Guest not found";

    private GuestErrorCodes() {
    }
}
