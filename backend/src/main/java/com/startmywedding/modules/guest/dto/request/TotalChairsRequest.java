package com.startmywedding.modules.guest.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import tools.jackson.databind.annotation.JsonDeserialize;

// Body of PUT /api/v1/couple/guests/chairs
@JsonIgnoreProperties(ignoreUnknown = true)
public record TotalChairsRequest(

        @Schema(description = "Whole number; null removes it", example = "100", nullable = true)
        @JsonDeserialize(using = WholeNumberDeserializer.class)
        @Min(1) @Max(5000) Integer totalChairs) {
}
