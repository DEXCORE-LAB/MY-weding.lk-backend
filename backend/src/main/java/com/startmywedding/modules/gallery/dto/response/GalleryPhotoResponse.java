package com.startmywedding.modules.gallery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record GalleryPhotoResponse(
        Long id,
        @Schema(description = "Can expire (60 minutes on S3), so don't store it") String url) {
}
