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
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.admin.dto.response.ReviewResultResponse;
import com.startmywedding.modules.admin.event.VendorApplicationReviewedEvent;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;
import com.startmywedding.modules.user.service.UserService;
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
    private final UserService userService = mock(UserService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AdminVendorApplicationService service = new AdminVendorApplicationService(reviewService,
            vendorAccountService, userService, events);

    @BeforeEach
    void vendorUser() {
        when(userService.getById(40L)).thenReturn(new UserResponse(40L, "lotus@example.com", Role.VENDOR,
                "Nimal Perera", null, "ACTIVE", true, NOW, VendorAccountStatus.APPROVED));
    }

    @Test
    void approveMovesTheVendorsAccount() {
        when(reviewService.approve(12L, 1L))
                .thenReturn(new ReviewedApplication(12L, 40L, VendorApplicationStatus.APPROVED, NOW, List.of(), null));

        assertThat(service.approve(12L, 1L))
                .isEqualTo(new ReviewResultResponse(12L, VendorApplicationStatus.APPROVED, NOW));
        verify(vendorAccountService).approve(40L);
        verify(vendorAccountService, never()).reject(40L);
        verify(events).publishEvent(new VendorApplicationReviewedEvent(12L, "lotus@example.com", "Nimal Perera",
                VendorApplicationStatus.APPROVED, List.of(), null));
    }

    @Test
    void rejectMovesTheVendorsAccount() {
        Set<RejectionReason> reasons = Set.of(RejectionReason.DOCUMENT_UNCLEAR);
        when(reviewService.reject(12L, 1L, reasons, " note "))
                .thenReturn(new ReviewedApplication(12L, 40L, VendorApplicationStatus.REJECTED, NOW,
                        List.of(RejectionReason.DOCUMENT_UNCLEAR), "note"));

        assertThat(service.reject(12L, 1L, reasons, " note ").status()).isEqualTo(VendorApplicationStatus.REJECTED);
        verify(vendorAccountService).reject(40L);
        verify(vendorAccountService, never()).approve(40L);
        // The saved reasons and note, not the raw request
        verify(events).publishEvent(new VendorApplicationReviewedEvent(12L, "lotus@example.com", "Nimal Perera",
                VendorApplicationStatus.REJECTED, List.of(RejectionReason.DOCUMENT_UNCLEAR), "note"));
    }

    @Test
    void alreadyReviewedNeverTouchesTheAccount() {
        DuplicateResourceException conflict = new DuplicateResourceException("x", "APPLICATION_ALREADY_REVIEWED");
        when(reviewService.approve(12L, 1L)).thenThrow(conflict);

        assertThatThrownBy(() -> service.approve(12L, 1L)).isSameAs(conflict);
        verifyNoInteractions(vendorAccountService, events);
    }

    @Test
    void accountThatIsNotPendingIsAConflict() {
        when(reviewService.approve(12L, 1L))
                .thenReturn(new ReviewedApplication(12L, 40L, VendorApplicationStatus.APPROVED, NOW, List.of(), null));
        doThrow(new InvalidVendorStatusTransitionException(VendorAccountStatus.REJECTED,
                VendorAccountStatus.APPROVED)).when(vendorAccountService).approve(40L);

        assertThatThrownBy(() -> service.approve(12L, 1L))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("VENDOR_STATUS_CONFLICT"));
        verifyNoInteractions(events);
    }
}
