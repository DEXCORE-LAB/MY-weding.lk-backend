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
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.event.PasswordChangedEvent;
import com.startmywedding.modules.user.repository.UserRepository;

// changePassword with a mocked repository and real BCrypt. No database.
class UserServiceChangePasswordTest {

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final UserService userService = new UserService(userRepository, passwordEncoder, eventPublisher);

    @Test
    void savesTheNewHashAndPublishesTheEvent() {
        User user = user();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        userService.changePassword(1L, "NewPassword2");

        verify(userRepository).save(user);
        assertThat(passwordEncoder.matches("NewPassword2", user.getPasswordHash())).isTrue();
        assertThat(passwordEncoder.matches("OldPassword1", user.getPasswordHash())).isFalse();

        ArgumentCaptor<PasswordChangedEvent> event = ArgumentCaptor.forClass(PasswordChangedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().userId()).isEqualTo(1L);
        assertThat(event.getValue().email()).isEqualTo("couple@example.com");
        assertThat(event.getValue().fullName()).isEqualTo("Nimal Perera");
        assertThat(event.getValue().changedAt()).isNotNull();
        // Neither the password nor its hash ends up in the event
        assertThat(event.getValue().toString()).doesNotContain("NewPassword2", user.getPasswordHash());
    }

    @Test
    void passwordOver72BytesIsRejected() {
        assertThatThrownBy(() -> userService.changePassword(1L, "a1" + "ශ".repeat(28)))
                .isInstanceOf(BadRequestException.class);
        verify(userRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void unknownUserReturns404() {
        when(userRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.changePassword(9L, "NewPassword2"))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(eventPublisher);
    }

    private User user() {
        User user = new User();
        user.setId(1L);
        user.setEmail("couple@example.com");
        user.setPasswordHash(passwordEncoder.encode("OldPassword1"));
        user.setFullName("Nimal Perera");
        user.setRole(Role.COUPLE);
        return user;
    }
}
