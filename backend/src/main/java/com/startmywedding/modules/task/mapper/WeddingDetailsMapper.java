package com.startmywedding.modules.task.mapper;

import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.entity.WeddingDetails;

public final class WeddingDetailsMapper {

    private WeddingDetailsMapper() {
    }

    // No row yet means nothing is set
    public static WeddingDetailsResponse toResponse(WeddingDetails details) {
        if (details == null) {
            return new WeddingDetailsResponse(null, null, null);
        }
        return new WeddingDetailsResponse(details.getWeddingDate(), details.getVenueName(), details.getDistrict());
    }
}
