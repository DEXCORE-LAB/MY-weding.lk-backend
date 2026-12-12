package com.startmywedding.modules.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.admin.dto.response.ReviewResultResponse;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.service.ReviewedApplication;
import com.startmywedding.modules.vendor.service.VendorApplicationReviewService;

// The steps only; AdminVendorReviewDbTest proves the transaction
class AdminVendorApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final VendorApplicationReviewService reviewService = mock(VendorApplicationReviewService.class);
    private final VendorAccountService vendorAccountService = mock(VendorAccountService.class);
    private final AdminVendorApplicationService service = new AdminVendorApplicationService(reviewService,
            vendorAccountService);

    @Test
    void approveMovesTheVendorsAccount() {
        when(reviewService.approve(12L, 1L))
                .thenReturn(new ReviewedApplication(12L, 40L, VendorApplicationStatus.APPROVED, NOW));

        assertThat(service.approve(12L, 1L))
                .isEqualTo(new ReviewResultResponse(12L, VendorApplicationStatus.APPROVED, NOW));
        verify(vendorAccountService).approve(40L);
        verify(vendorAccountService, never()).reject(40L);
    }

    @Test
    void rejectMovesTheVendorsAccount() {
        Set<RejectionReason> reasons = Set.of(RejectionReason.DOCUMENT_UNCLEAR);
        when(reviewService.reject(12L, 1L, reasons, "note"))
                .thenReturn(new ReviewedApplication(12L, 40L, VendorApplicationStatus.REJECTED, NOW));

        assertThat(service.reject(12L, 1L, reasons, "note").status()).isEqualTo(VendorApplicationStatus.REJECTED);
        verify(vendorAccountService).reject(40L);
        verify(vendorAccountService, never()).approve(40L);
    }

    @Test
    void alreadyReviewedNeverTouchesTheAccount() {
        DuplicateResourceException conflict = new DuplicateResourceException("x", "APPLICATION_ALREADY_REVIEWED");
        when(reviewService.approve(12L, 1L)).thenThrow(conflict);

        assertThatThrownBy(() -> service.approve(12L, 1L)).isSameAs(conflict);
        verifyNoInteractions(vendorAccountService);
    }

    @Test
    void accountThatIsNotPendingIsAConflict() {
        when(reviewService.approve(12L, 1L))
                .thenReturn(new ReviewedApplication(12L, 40L, VendorApplicationStatus.APPROVED, NOW));
        doThrow(new InvalidVendorStatusTransitionException(VendorAccountStatus.REJECTED,
                VendorAccountStatus.APPROVED)).when(vendorAccountService).approve(40L);

        assertThatThrownBy(() -> service.approve(12L, 1L))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("VENDOR_STATUS_CONFLICT"));
    }
}
