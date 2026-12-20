package com.startmywedding.modules.invitation.dto.response;

import java.time.LocalDate;

// Only ever sent to the couple who owns the household: the url contains the secret token.
public record RsvpLinkResponse(
        String url,
        LocalDate deadline) {
}
