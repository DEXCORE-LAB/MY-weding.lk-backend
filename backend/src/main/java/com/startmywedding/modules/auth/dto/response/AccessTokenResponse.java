package com.startmywedding.modules.auth.dto.response;

// Result of /refresh. expiresIn is in seconds.
public record AccessTokenResponse(String accessToken, long expiresIn) {
}
