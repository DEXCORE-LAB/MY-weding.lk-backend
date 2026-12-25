package com.startmywedding.modules.vendor.dto.response;

import java.time.Instant;

/**
 * One portfolio photo (SMW-122). The url expires on S3 (60 min), so the frontend must not store it.
 * caption is null when the vendor wrote none.
 */
public record PortfolioPhotoResponse(Long id, String url, String caption, Instant createdAt) {
}
