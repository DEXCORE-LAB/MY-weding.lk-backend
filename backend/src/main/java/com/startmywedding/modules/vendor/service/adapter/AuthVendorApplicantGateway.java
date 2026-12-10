package com.startmywedding.modules.vendor.service.adapter;

import org.springframework.stereotype.Component;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.modules.auth.service.VendorApplicationService;
import com.startmywedding.modules.vendor.service.VendorApplicationErrorCodes;
import com.startmywedding.modules.vendor.service.port.VendorApplicantGateway;

/**
 * Connects our gateway port to the auth module's VendorApplicationService (SMW-96, step 5a).
 * Only LP's 401 is translated (to APPLICATION_TOKEN_INVALID); every other error passes through unchanged.
 */
@Component
public class AuthVendorApplicantGateway implements VendorApplicantGateway {

    private final VendorApplicationService applicationService;

    public AuthVendorApplicantGateway(VendorApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @Override
    public Long requireApplicant(String token) {
        try {
            return applicationService.requireApplicant(token);
        } catch (UnauthorizedException ex) {
            throw invalidToken(ex);
        }
    }

    // Joins the caller's transaction, like LP's method does
    @Override
    public Long submitApplication(String token) {
        try {
            return applicationService.submitApplication(token);
        } catch (UnauthorizedException ex) {
            throw invalidToken(ex);
        }
    }

    // Keeps LP's exception as the cause, so the logs still show where it came from
    private static UnauthorizedException invalidToken(UnauthorizedException original) {
        UnauthorizedException withCode = new UnauthorizedException(VendorApplicationErrorCodes.INVALID_TOKEN_MESSAGE,
                VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID);
        withCode.initCause(original);
        return withCode;
    }
}
