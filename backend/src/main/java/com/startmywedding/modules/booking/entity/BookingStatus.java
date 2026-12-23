package com.startmywedding.modules.booking.entity;

/**
 * A booking's life (SMW-133). PENDING, ACCEPTED and CONFIRMED are active; the rest are final.
 * CONFIRMED is set only by payment (Sprint 4).
 */
public enum BookingStatus {
    PENDING,
    ACCEPTED,
    CONFIRMED,
    COMPLETED,
    REJECTED,
    CANCELLED;

    public boolean isActive() {
        return this == PENDING || this == ACCEPTED || this == CONFIRMED;
    }
}
