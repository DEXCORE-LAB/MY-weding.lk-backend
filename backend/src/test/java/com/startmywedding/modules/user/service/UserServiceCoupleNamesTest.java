package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class UserServiceCoupleNamesTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private UserService userService;

    @Test
    void returnsTheTwoNames() {
        User user = new User();
        user.setRole(Role.COUPLE);
        user.setCoupleNames("Nimali", "Kasun");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        assertThat(userService.findCoupleNames(7L)).contains(new CoupleNames("Nimali", "Kasun"));
    }

    @Test
    void olderCoupleHasNullNames() {
        User user = new User();
        user.setRole(Role.COUPLE);
        user.setFullName("Old Couple");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        assertThat(userService.findCoupleNames(7L)).contains(new CoupleNames(null, null));
    }

    @Test
    void unknownUserIsEmpty() {
        when(userRepository.findById(7L)).thenReturn(Optional.empty());

        assertThat(userService.findCoupleNames(7L)).isEmpty();
    }
}
