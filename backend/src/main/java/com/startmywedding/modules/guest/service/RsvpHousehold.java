package com.startmywedding.modules.guest.service;

import java.util.List;

import com.startmywedding.modules.guest.entity.RsvpStatus;

/**
 * What the public RSVP page may show: the household name and its guests' names and answers.
 * No phones, emails or tables. coupleUserId is for looking up the couple on the server: never return it.
 */
public record RsvpHousehold(Long coupleUserId, String name, List<Guest> guests) {

    public record Guest(Long id, String fullName, RsvpStatus rsvpStatus) {
    }
}
