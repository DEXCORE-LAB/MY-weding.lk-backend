package com.startmywedding.modules.guest.service;

import java.util.List;

import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;

/**
 * One of the couple's households with its guests' answers, for the couple's RSVP page (SMW-127).
 * No phones, emails or tables: the page doesn't need them.
 */
public record HouseholdReplies(Long householdId, String name, HouseholdType type, List<Guest> guests) {

    // rsvpUpdatedBy says who gave the answer; null until there is one
    public record Guest(Long id, String fullName, RsvpStatus rsvpStatus, RsvpUpdatedBy rsvpUpdatedBy) {
    }
}
