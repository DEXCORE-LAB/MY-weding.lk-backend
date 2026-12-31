package com.startmywedding.modules.guest.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record TotalChairsResponse(

        @Schema(description = "Null when it isn't set", example = "100", nullable = true)
        Integer totalChairs) {
}
