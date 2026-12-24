package com.startmywedding.modules.forum.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

// Who hid a post, when and why. Admin responses only
public record ForumHiddenInfo(
        Instant at,
        @Schema(description = "The admin's name. Null if the account is gone", nullable = true)
        String byName,
        String reason) {
}
