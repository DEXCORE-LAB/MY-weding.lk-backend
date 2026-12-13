package com.startmywedding.modules.admin.service;

import java.util.Collection;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.admin.dto.response.ReviewResultResponse;
import com.startmywedding.modules.admin.event.VendorApplicationReviewedEvent;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.service.ReviewedApplication;
import com.startmywedding.modules.vendor.service.VendorApplicationErrorCodes;
import com.startmywedding.modules.vendor.service.VendorApplicationReviewService;

/**
 * Approve or reject a vendor application (SMW-105). ONE transaction changes vendor_application,
 * vendor.status and users.vendor_status, so they always agree: any error undoes all three.
 * The vendor's email is sent by VendorReviewEmailListener after the commit.
 */
@Service
public class AdminVendorApplicationService {

    private static final Logger log = LoggerFactory.getLogger(AdminVendorApplicationService.class);

    private final VendorApplicationReviewService reviewService;
    private final VendorAccountService vendorAccountService;
    private final UserService userService;
    private final ApplicationEventPublisher events;

    public AdminVendorApplicationService(VendorApplicationReviewService reviewService,
            VendorAccountService vendorAccountService, UserService userService, ApplicationEventPublisher events) {
        this.reviewService = reviewService;
        this.vendorAccountService = vendorAccountService;
        this.userService = userService;
        this.events = events;
    }

    @Transactional
    public ReviewResultResponse approve(Long applicationId, Long adminId) {
        ReviewedApplication reviewed = reviewService.approve(applicationId, adminId);
        moveAccount(reviewed, vendorAccountService::approve);
        return finish(reviewed, adminId);
    }

    @Transactional
    public ReviewResultResponse reject(Long applicationId, Long adminId, Collection<RejectionReason> reasons,
            String note) {
        ReviewedApplication reviewed = reviewService.reject(applicationId, adminId, reasons, note);
        moveAccount(reviewed, vendorAccountService::reject);
        return finish(reviewed, adminId);
    }

    // The account isn't PENDING_REVIEW although the application was: bad data, so 409 and a full rollback
    private static void moveAccount(ReviewedApplication reviewed, Consumer<Long> move) {
        try {
            move.accept(reviewed.userId());
        } catch (InvalidVendorStatusTransitionException ex) {
            log.warn("Application {} not reviewed: the vendor account isn't pending", reviewed.id());
            throw new DuplicateResourceException(VendorApplicationErrorCodes.STATUS_CONFLICT_MESSAGE,
                    VendorApplicationErrorCodes.VENDOR_STATUS_CONFLICT);
        }
    }

    private ReviewResultResponse finish(ReviewedApplication reviewed, Long adminId) {
        UserResponse vendor = userService.getById(reviewed.userId());
        events.publishEvent(new VendorApplicationReviewedEvent(reviewed.id(), vendor.email(), vendor.fullName(),
                reviewed.status(), reviewed.reasons(), reviewed.note()));
        log.info("Vendor application {} {} by admin {}", reviewed.id(), reviewed.status(), adminId);
        return new ReviewResultResponse(reviewed.id(), reviewed.status(), reviewed.reviewedAt());
    }
}
