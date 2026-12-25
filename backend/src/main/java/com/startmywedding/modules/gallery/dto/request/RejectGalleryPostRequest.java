package com.startmywedding.modules.gallery.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Body of POST /api/v1/admin/gallery/submissions/{id}/reject
public record RejectGalleryPostRequest(
        @Schema(description = "Shown to the couple. Up to 500 characters. Trimmed.",
                example = "The second photo is blurry. Please replace it.")
        @NotBlank(message = "Tell the couple what to change") @Size(max = 500) String reason) {
}
