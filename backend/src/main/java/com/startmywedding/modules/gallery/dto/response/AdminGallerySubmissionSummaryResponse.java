package com.startmywedding.modules.gallery.dto.response;

import java.time.Instant;
import java.time.LocalDate;

import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;
import com.startmywedding.modules.gallery.entity.WeddingStyle;
import com.startmywedding.modules.vendor.entity.District;

// One row of the admin list
public record AdminGallerySubmissionSummaryResponse(
        Long id,
        GalleryVersionStatus status,
        String brideName,
        String groomName,
        LocalDate weddingDate,
        District district,
        WeddingStyle style,
        String coverUrl,
        Instant submittedAt) {
}
