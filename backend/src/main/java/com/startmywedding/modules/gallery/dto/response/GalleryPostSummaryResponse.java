package com.startmywedding.modules.gallery.dto.response;

import java.time.LocalDate;

import com.startmywedding.modules.gallery.entity.WeddingStyle;
import com.startmywedding.modules.vendor.entity.District;

// Public: approved content only
public record GalleryPostSummaryResponse(
        Long id,
        String brideName,
        String groomName,
        LocalDate weddingDate,
        District district,
        WeddingStyle style,
        String coverUrl) {
}
