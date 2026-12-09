package com.startmywedding.modules.auth.dto.response;

// /verify-email for a vendor (SMW-90): the one-time token for the application form. expiresIn is in seconds.
public record VerifyEmailResponse(String applicationToken, long expiresIn) {
}
