package com.startmywedding.modules.gallery.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Body of PUT /api/v1/couple/gallery/post. Names, date and district come from the account, never from here.
public record GalleryPostRequest(
        // String, not the enum, so an unknown code is a field error instead of "Malformed request body"
        @Schema(description = "PORUWA, BEACH, GARDEN, BALLROOM or DESTINATION", example = "GARDEN")
        @NotNull(message = "Choose a wedding style")
        @Pattern(regexp = STYLES, message = "Choose a style from the list") String style,

        @Schema(description = "Plain text, up to 2000 characters. Trimmed.",
                example = "We got married in my grandmother's garden.")
        @NotBlank(message = "Tell your story") @Size(max = 2000) String story,

        @Schema(description = "1 to 10 ids from POST /photos or from the current post, in order. The first is the cover.",
                example = "[1, 2, 3]")
        @NotEmpty(message = "Add at least one photo")
        @Size(max = 10, message = "Choose up to 10 photos") List<@NotNull Long> photoIds) {

    public static final String STYLES = "PORUWA|BEACH|GARDEN|BALLROOM|DESTINATION";
}
