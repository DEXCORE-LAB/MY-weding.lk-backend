package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.entity.UserStatus;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;
import com.startmywedding.modules.user.repository.UserRepository;

// Vendor re-apply (SMW-90) with a mocked repository. No database.
class UserServiceRestartVendorRegistrationTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final UserService userService = new UserService(userRepository, passwordEncoder, eventPublisher);

    @Test
    void rejectedVendorStartsAgainWithTheNewDetails() {
        User vendor = vendorAt(VendorAccountStatus.REJECTED);
        when(userRepository.save(vendor)).thenReturn(vendor);

        UserResponse result = userService.restartVendorRegistration(2L, "NewPassword1", "  New Name ", " +94771234567 ");

        assertThat(vendor.getVendorStatus()).isEqualTo(VendorAccountStatus.EMAIL_NOT_VERIFIED);
        assertThat(vendor.isEmailVerified()).isFalse();
        assertThat(passwordEncoder.matches("NewPassword1", vendor.getPasswordHash())).isTrue();
        assertThat(vendor.getFullName()).isEqualTo("New Name");
        assertThat(vendor.getPhone()).isEqualTo("+94771234567");
        assertThat(result.vendorStatus()).isEqualTo(VendorAccountStatus.EMAIL_NOT_VERIFIED);
        assertThat(result.emailVerified()).isFalse();
        // Not a "password changed" email: the caller sends a new code instead
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void worksFromEmailNotVerifiedAndApplicationNotSubmittedToo() {
        for (VendorAccountStatus status : new VendorAccountStatus[] { VendorAccountStatus.EMAIL_NOT_VERIFIED,
                VendorAccountStatus.APPLICATION_NOT_SUBMITTED }) {
            User vendor = vendorAt(status);
            when(userRepository.save(vendor)).thenReturn(vendor);

            userService.restartVendorRegistration(2L, "NewPassword1", "New Name", null);

            assertThat(vendor.getVendorStatus()).as(status.name()).isEqualTo(VendorAccountStatus.EMAIL_NOT_VERIFIED);
            assertThat(vendor.getPhone()).isNull();
        }
    }

    @Test
    void pendingReviewOrApprovedVendorIsRefusedAndNothingIsSaved() {
        for (VendorAccountStatus status : new VendorAccountStatus[] { VendorAccountStatus.PENDING_REVIEW,
                VendorAccountStatus.APPROVED }) {
            User vendor = vendorAt(status);
            String oldHash = vendor.getPasswordHash();

            assertThatThrownBy(() -> userService.restartVendorRegistration(2L, "NewPassword1", "New Name", null))
                    .isInstanceOf(InvalidVendorStatusTransitionException.class);
            assertThat(vendor.getPasswordHash()).isEqualTo(oldHash);
        }
        verify(userRepository, never()).save(any());
    }

    @Test
    void disabledAccountIsNeverReopened() {
        User vendor = vendorAt(VendorAccountStatus.REJECTED);
        vendor.setStatus(UserStatus.DISABLED);

        assertThatThrownBy(() -> userService.restartVendorRegistration(2L, "NewPassword1", "New Name", null))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessage("Email already registered");
        verify(userRepository, never()).save(any());
    }

    @Test
    void tooLongPasswordIsRefusedBeforeAnything() {
        assertThatThrownBy(() -> userService.restartVendorRegistration(2L, "a1".repeat(40), "New Name", null))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(userRepository);
    }

    // A vendor already at the given status, returned by the locking finder
    private User vendorAt(VendorAccountStatus status) {
        User user = new User();
        user.setId(2L);
        user.setEmail("vendor@example.com");
        user.setPasswordHash(passwordEncoder.encode("OldPassword1"));
        user.setFullName("Old Name");
        user.setRole(Role.VENDOR);
        user.setEmailVerified(true);
        user.startVendorRegistration();
        switch (status) {
            case EMAIL_NOT_VERIFIED -> user.setEmailVerified(false);
            case APPLICATION_NOT_SUBMITTED -> user.moveVendorStatus(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);
            default -> {
                user.moveVendorStatus(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);
                user.moveVendorStatus(VendorAccountStatus.PENDING_REVIEW);
                if (status != VendorAccountStatus.PENDING_REVIEW) {
                    user.moveVendorStatus(status);
                }
            }
        }
        when(userRepository.findWithLockById(2L)).thenReturn(Optional.of(user));
        return user;
    }
}
