package com.startmywedding.modules.gallery.dto.response;

import java.time.LocalDate;
import java.util.List;

import com.startmywedding.modules.gallery.entity.WeddingStyle;
import com.startmywedding.modules.vendor.entity.District;

import io.swagger.v3.oas.annotations.media.Schema;

// Public: approved content only
public record GalleryPostDetailResponse(
        Long id,
        String brideName,
        String groomName,
        LocalDate weddingDate,
        District district,
        WeddingStyle style,
        String story,
        @Schema(description = "In order; the first is the cover. They can expire, so don't store them")
        List<String> photoUrls) {
}
