package com.startmywedding.modules.gallery.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

public record AdminGallerySubmissionResponse(
        CoupleGalleryPostResponse.Version submission,

        @Schema(description = "Null while it waits", nullable = true)
        Instant reviewedAt,

        @Schema(description = "The public version, to compare an edit with. Null when there is none, or when this "
                + "submission is the public version", nullable = true)
        CoupleGalleryPostResponse.Version published) {
}
