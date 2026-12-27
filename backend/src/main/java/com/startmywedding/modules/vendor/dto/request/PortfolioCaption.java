package com.startmywedding.modules.vendor.dto.request;

import com.startmywedding.modules.vendor.service.PortfolioErrorCodes;

import jakarta.validation.constraints.Size;

/**
 * The optional caption of a portfolio upload (SMW-122), already trimmed. The service validates it after the
 * approval check, so a too long caption gives the usual 400 "Validation failed" with fieldErrors[caption].
 */
public record PortfolioCaption(
        @Size(max = PortfolioErrorCodes.CAPTION_MAX)
        String caption) {
}
