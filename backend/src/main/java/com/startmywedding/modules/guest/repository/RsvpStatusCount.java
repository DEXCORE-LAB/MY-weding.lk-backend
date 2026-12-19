package com.startmywedding.modules.guest.repository;

import com.startmywedding.modules.guest.entity.RsvpStatus;

/**
 * How many of a couple's guests have one RSVP status. Statuses with no guests aren't returned.
 */
public interface RsvpStatusCount {

    RsvpStatus getStatus();

    long getTotal();
}
