package com.startmywedding.modules.guest.mapper;

import com.startmywedding.modules.guest.dto.response.GuestResponse;
import com.startmywedding.modules.guest.entity.Guest;

public final class GuestMapper {

    private GuestMapper() {
    }

    // The household must already be loaded (join fetch), or this runs an extra query.
    public static GuestResponse toResponse(Guest guest) {
        return new GuestResponse(
                guest.getId(),
                guest.getHousehold().getId(),
                guest.getHousehold().getName(),
                guest.getHousehold().getType(),
                guest.getFullName(),
                guest.getPhone(),
                guest.getEmail(),
                guest.getSide(),
                guest.getRsvpStatus(),
                guest.getRsvpUpdatedBy(),
                guest.getRsvpUpdatedAt(),
                guest.getTableLabel());
    }
}
