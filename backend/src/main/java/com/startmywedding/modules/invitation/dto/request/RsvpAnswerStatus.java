package com.startmywedding.modules.invitation.dto.request;

import com.startmywedding.modules.guest.entity.RsvpStatus;

/**
 * What a guest can answer through the link. No PENDING: that only means "not answered yet".
 */
public enum RsvpAnswerStatus {
    ACCEPTED,
    DECLINED,
    MAYBE;

    public RsvpStatus toGuestStatus() {
        return RsvpStatus.valueOf(name());
    }
}
