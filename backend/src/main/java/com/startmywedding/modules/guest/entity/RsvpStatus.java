package com.startmywedding.modules.guest.entity;

/**
 * A guest's own RSVP answer. Only ACCEPTED guests can get a table.
 */
public enum RsvpStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    MAYBE
}
