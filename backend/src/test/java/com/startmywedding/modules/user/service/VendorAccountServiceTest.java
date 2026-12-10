package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;
import com.startmywedding.modules.user.repository.UserRepository;

// VendorAccountService with a mocked repository. No database.
class VendorAccountServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final VendorAccountService service = new VendorAccountService(userRepository);

    @Test
    void submitMovesToPendingReview() {
        User vendor = vendor(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);

        service.submitApplication(1L);

        assertThat(vendor.getVendorStatus()).isEqualTo(VendorAccountStatus.PENDING_REVIEW);
        verify(userRepository).save(vendor);
    }

    @Test
    void approveAndRejectWorkFromPendingReview() {
        User first = vendor(VendorAccountStatus.PENDING_REVIEW);
        service.approve(1L);
        assertThat(first.getVendorStatus()).isEqualTo(VendorAccountStatus.APPROVED);

        User second = vendor(VendorAccountStatus.PENDING_REVIEW);
        service.reject(1L);
        assertThat(second.getVendorStatus()).isEqualTo(VendorAccountStatus.REJECTED);
    }

    @Test
    void approvedVendorCantGoBackToReview() {
        User vendor = vendor(VendorAccountStatus.APPROVED);

        assertThatThrownBy(() -> service.submitApplication(1L))
                .isInstanceOf(InvalidVendorStatusTransitionException.class);

        assertThat(vendor.getVendorStatus()).isEqualTo(VendorAccountStatus.APPROVED);
        verify(userRepository, never()).save(any());
    }

    @Test
    void cantApproveBeforeTheApplicationIsSubmitted() {
        vendor(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);

        assertThatThrownBy(() -> service.approve(1L)).isInstanceOf(InvalidVendorStatusTransitionException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void coupleCantBeApproved() {
        User couple = user(Role.COUPLE);
        when(userRepository.findWithLockById(1L)).thenReturn(Optional.of(couple));

        assertThatThrownBy(() -> service.approve(1L)).isInstanceOf(InvalidVendorStatusTransitionException.class);
    }

    @Test
    void unknownUserIs404() {
        when(userRepository.findWithLockById(9L)).thenReturn(Optional.empty());
        when(userRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.approve(9L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getStatus(9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getStatusIsEmptyForCouples() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(Role.COUPLE)));

        assertThat(service.getStatus(1L)).isEmpty();
    }

    @Test
    void getStatusReturnsTheVendorStatus() {
        User vendor = user(Role.VENDOR);
        vendor.startVendorRegistration();
        when(userRepository.findById(1L)).thenReturn(Optional.of(vendor));

        assertThat(service.getStatus(1L)).contains(VendorAccountStatus.EMAIL_NOT_VERIFIED);
    }

    // A vendor already at the given status, returned by the locking finder
    private User vendor(VendorAccountStatus status) {
        User user = user(Role.VENDOR);
        user.startVendorRegistration();
        walkTo(user, status);
        when(userRepository.findWithLockById(1L)).thenReturn(Optional.of(user));
        return user;
    }

    private static void walkTo(User user, VendorAccountStatus status) {
        switch (status) {
            case EMAIL_NOT_VERIFIED -> { }
            case APPLICATION_NOT_SUBMITTED -> user.moveVendorStatus(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);
            case PENDING_REVIEW -> {
                walkTo(user, VendorAccountStatus.APPLICATION_NOT_SUBMITTED);
                user.moveVendorStatus(VendorAccountStatus.PENDING_REVIEW);
            }
            case APPROVED, REJECTED -> {
                walkTo(user, VendorAccountStatus.PENDING_REVIEW);
                user.moveVendorStatus(status);
            }
        }
    }

    private static User user(Role role) {
        User user = new User();
        user.setId(1L);
        user.setEmail("vendor@example.com");
        user.setPasswordHash("hash");
        user.setFullName("Saman Studio");
        user.setRole(role);
        return user;
    }
}
