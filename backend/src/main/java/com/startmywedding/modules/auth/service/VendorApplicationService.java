package com.startmywedding.modules.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;

/**
 * For the vendor application endpoint (SMW-96, vendor module). A vendor can't log in before approval,
 * so the form is sent with the one-time token from /verify-email instead of a login.
 *
 * Endpoint (agreed): POST /api/v1/vendor-applications, header X-Vendor-Application-Token: <token>.
 * It must be listed in PublicEndpoints (not under /api/v1/vendor/**, which needs the VENDOR role).
 *
 * Use:
 *   requireApplicant(token)  - check only (e.g. before uploading files); returns the vendor's user id
 *   submitApplication(token) - call FIRST inside your own @Transactional method that saves the
 *                              application. It uses the token and moves the vendor to PENDING_REVIEW;
 *                              if your save fails, the rollback undoes both, so the vendor can retry.
 * Both throw 401 "Invalid or expired application token" for anything wrong. Never log the token.
 */
@Service
public class VendorApplicationService {

    public static final String TOKEN_HEADER = "X-Vendor-Application-Token";
    // Same message for unknown, used, expired tokens and wrong accounts, so they can't be told apart
    public static final String INVALID_APPLICATION_TOKEN = "Invalid or expired application token";

    private static final Logger log = LoggerFactory.getLogger(VendorApplicationService.class);

    private final VendorApplicationTokenService tokenService;
    private final UserService userService;
    private final VendorAccountService vendorAccountService;

    public VendorApplicationService(VendorApplicationTokenService tokenService, UserService userService,
            VendorAccountService vendorAccountService) {
        this.tokenService = tokenService;
        this.userService = userService;
        this.vendorAccountService = vendorAccountService;
    }

    /**
     * Checks the token without using it. Returns the vendor's user id.
     */
    @Transactional(readOnly = true)
    public Long requireApplicant(String rawToken) {
        Long userId = tokenService.findOpenUserId(rawToken).orElseThrow(VendorApplicationService::invalid);
        requireWaitingForApplication(userId);
        return userId;
    }

    /**
     * Uses the token and moves the vendor APPLICATION_NOT_SUBMITTED -> PENDING_REVIEW.
     * Returns the vendor's user id (for the vendor row). Joins the caller's transaction.
     */
    @Transactional
    public Long submitApplication(String rawToken) {
        // Account first, so a token for a wrong account is never used up
        Long userId = tokenService.findOpenUserId(rawToken).orElseThrow(VendorApplicationService::invalid);
        requireWaitingForApplication(userId);

        Long consumedFor = tokenService.consume(rawToken).orElseThrow(VendorApplicationService::invalid);
        vendorAccountService.submitApplication(consumedFor);
        log.info("Vendor application submitted for user {}", consumedFor);
        return consumedFor;
    }

    // Active vendor that verified the email and hasn't submitted yet
    private void requireWaitingForApplication(Long userId) {
        UserAccount account = userService.findAccountById(userId).orElseThrow(VendorApplicationService::invalid);
        if (!account.active() || account.role() != Role.VENDOR
                || account.vendorStatus() != VendorAccountStatus.APPLICATION_NOT_SUBMITTED) {
            throw invalid();
        }
    }

    private static UnauthorizedException invalid() {
        return new UnauthorizedException(INVALID_APPLICATION_TOKEN);
    }
}
