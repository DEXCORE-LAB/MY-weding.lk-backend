package com.startmywedding.modules.booking.service;

// Machine-readable ErrorResponse.code values for bookings (SMW-133)
public final class BookingErrorCodes {

    // The couple has no wedding date yet, 400
    public static final String WEDDING_DATE_REQUIRED = "WEDDING_DATE_REQUIRED";
    public static final String DATE_REQUIRED_MESSAGE = "Add your wedding date before sending a booking request";

    // The wedding date is before today (Sri Lanka date), 400
    public static final String WEDDING_DATE_PASSED = "WEDDING_DATE_PASSED";
    public static final String DATE_PASSED_MESSAGE = "Your wedding date has already passed";
    // Same code when the vendor tries to accept after the wedding date (LP)
    public static final String VENDOR_DATE_PASSED_MESSAGE = "The wedding date has already passed";

    // The couple tried to clear the wedding date while PENDING or ACCEPTED bookings exist, 409 (LP)
    public static final String WEDDING_DATE_HAS_OPEN_REQUESTS = "WEDDING_DATE_HAS_OPEN_REQUESTS";
    public static final String OPEN_REQUESTS_MESSAGE =
            "You have open booking requests. Cancel them before removing your wedding date.";

    // The same package is already on another active booking of this couple, 409
    public static final String PACKAGE_ALREADY_ON_TASK = "PACKAGE_ALREADY_ON_TASK";
    public static final String PACKAGE_ALREADY_ON_TASK_MESSAGE = "You already have a request for this package";

    // A move the booking's status doesn't allow (also after someone else changed it first), 409
    public static final String BOOKING_STATUS_CHANGE_NOT_ALLOWED = "BOOKING_STATUS_CHANGE_NOT_ALLOWED";
    public static final String CANCEL_NOT_ALLOWED_MESSAGE = "Only a pending or accepted booking can be cancelled";
    public static final String RESPOND_NOT_ALLOWED_MESSAGE = "Only a pending request can be accepted or rejected";

    public static final String BOOKING_NOT_FOUND = "Booking not found";

    private BookingErrorCodes() {
    }
}
