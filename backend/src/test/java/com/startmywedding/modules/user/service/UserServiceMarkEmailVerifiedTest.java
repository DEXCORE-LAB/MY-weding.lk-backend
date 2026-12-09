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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.repository.UserRepository;

// markEmailVerified with a mocked repository. No database.
class UserServiceMarkEmailVerifiedTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final UserService userService = new UserService(userRepository, mock(PasswordEncoder.class),
            mock(ApplicationEventPublisher.class));

    @Test
    void verifiesAnUnverifiedUser() {
        User user = user(false);
        when(userRepository.findWithLockById(1L)).thenReturn(Optional.of(user));

        assertThat(userService.markEmailVerified(1L)).isTrue();

        assertThat(user.isEmailVerified()).isTrue();
        verify(userRepository).save(user);
    }

    @Test
    void alreadyVerifiedUserIsLeftAlone() {
        when(userRepository.findWithLockById(1L)).thenReturn(Optional.of(user(true)));

        assertThat(userService.markEmailVerified(1L)).isFalse();

        verify(userRepository, never()).save(any());
    }

    @Test
    void vendorMovesOnToTheApplicationStep() {
        User vendor = user(false);
        vendor.setRole(Role.VENDOR);
        vendor.startVendorRegistration();
        when(userRepository.findWithLockById(1L)).thenReturn(Optional.of(vendor));

        assertThat(userService.markEmailVerified(1L)).isTrue();

        assertThat(vendor.isEmailVerified()).isTrue();
        assertThat(vendor.getVendorStatus()).isEqualTo(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);
        verify(userRepository).save(vendor);
    }

    @Test
    void coupleGetsNoVendorStatus() {
        User couple = user(false);
        when(userRepository.findWithLockById(1L)).thenReturn(Optional.of(couple));

        userService.markEmailVerified(1L);

        assertThat(couple.getVendorStatus()).isNull();
    }

    @Test
    void unknownUserReturns404() {
        when(userRepository.findWithLockById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.markEmailVerified(9L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static User user(boolean emailVerified) {
        User user = new User();
        user.setId(1L);
        user.setEmail("couple@example.com");
        user.setPasswordHash("hash");
        user.setFullName("Nimal Perera");
        user.setRole(Role.COUPLE);
        user.setEmailVerified(emailVerified);
        return user;
    }
}
