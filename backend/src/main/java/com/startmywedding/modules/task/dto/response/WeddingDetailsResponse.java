package com.startmywedding.modules.task.dto.response;

import java.time.LocalDate;

import com.startmywedding.modules.vendor.entity.District;

import io.swagger.v3.oas.annotations.media.Schema;

// The couple's wedding details. Every field is null until the couple sets it.
public record WeddingDetailsResponse(
        @Schema(example = "2027-03-14", nullable = true) LocalDate weddingDate,
        @Schema(example = "Cinnamon Grand", nullable = true) String venueName,
        @Schema(example = "COLOMBO", nullable = true) District district) {
}
