package com.startmywedding.modules.vendor.service.port;

/**
 * What the vendor module needs from the auth module's application token (SMW-96).
 * The real adapter calls VendorApplicationService (step 5a); tests mock this.
 * Both methods throw a 401 for a missing, wrong, expired or used token.
 */
public interface VendorApplicantGateway {

    // Checks the token without using it; returns the vendor's user id
    Long requireApplicant(String token);

    // Uses the token and moves the account to PENDING_REVIEW; call first inside the saving transaction
    Long submitApplication(String token);
}
