package com.startmywedding.modules.gallery.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;
import com.startmywedding.modules.gallery.entity.WeddingStyle;
import com.startmywedding.modules.vendor.entity.District;

import io.swagger.v3.oas.annotations.media.Schema;

// The couple's own view of their post. Never use it for a public endpoint: it has waiting and rejected content.
public record CoupleGalleryPostResponse(
        @Schema(description = "For the public link. Null until a version is approved", nullable = true)
        Long postId,

        @Schema(description = "If the couple can create or edit their post now")
        boolean canPost,

        @Schema(description = "Why not: GALLERY_BOOKING_REQUIRED, GALLERY_WEDDING_DETAILS_REQUIRED or "
                + "GALLERY_NAMES_REQUIRED. Null when canPost is true", nullable = true)
        String blockedReason,

        @Schema(description = "What everyone sees now. Null when nothing is approved", nullable = true)
        Version published,

        @Schema(description = "The version that is waiting for an admin or was rejected", nullable = true)
        Version submission,

        @Schema(description = "Uploaded photos that are in neither version, oldest first. They count towards the limit "
                + "of 20. Use them in PUT /post or delete them; the next save deletes the ones it doesn't use")
        List<GalleryPhotoResponse> unusedPhotos) {

    public record Version(
            Long id,
            GalleryVersionStatus status,
            String brideName,
            String groomName,
            LocalDate weddingDate,
            District district,
            WeddingStyle style,
            String story,
            @Schema(description = "In order; the first is the cover")
            List<GalleryPhotoResponse> photos,
            Instant submittedAt,
            @Schema(description = "Only when REJECTED", nullable = true)
            String rejectReason) {
    }
}
