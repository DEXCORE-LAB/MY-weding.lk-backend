package com.startmywedding.modules.support.service;

// Machine-readable ErrorResponse.code values and messages for support tickets (SMW-138)
public final class SupportErrorCodes {

    // A new message in a closed ticket, 409
    public static final String SUPPORT_TICKET_CLOSED = "SUPPORT_TICKET_CLOSED";
    public static final String TICKET_CLOSED_MESSAGE = "This ticket is closed. Open a new ticket if you need more help.";

    // Also for someone else's ticket, so nobody learns that it exists
    public static final String TICKET_NOT_FOUND = "Ticket not found";

    private SupportErrorCodes() {
    }
}
