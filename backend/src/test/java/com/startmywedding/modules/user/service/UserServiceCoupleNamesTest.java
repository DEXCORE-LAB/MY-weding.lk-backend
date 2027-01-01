package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

    @Test
    void emptyNamesGetFilled() {
        User user = couple(null, null);

        assertThat(userService.fillEmptyCoupleNames(7L, "Demo Bride", "Demo Groom")).isTrue();

        assertNames(user, "Demo Bride", "Demo Groom");
        verify(userRepository).save(user);
    }

    @Test
    void existingNamesStay() {
        User user = couple("Nimali", "Kasun");

        assertThat(userService.fillEmptyCoupleNames(7L, "Demo Bride", "Demo Groom")).isFalse();

        assertNames(user, "Nimali", "Kasun");
        verify(userRepository, never()).save(any());
    }

    @Test
    void onlyTheEmptyNameGetsFilled() {
        User noGroom = couple("Nimali", null);
        assertThat(userService.fillEmptyCoupleNames(7L, "Demo Bride", "Demo Groom")).isTrue();
        assertNames(noGroom, "Nimali", "Demo Groom");

        User noBride = couple(" ", "Kasun");
        assertThat(userService.fillEmptyCoupleNames(7L, "Demo Bride", "Demo Groom")).isTrue();
        assertNames(noBride, "Demo Bride", "Kasun");
    }

    @Test
    void otherRolesGetNoNames() {
        User vendor = new User();
        vendor.setRole(Role.VENDOR);
        when(userRepository.findWithLockById(7L)).thenReturn(Optional.of(vendor));

        assertThat(userService.fillEmptyCoupleNames(7L, "Demo Bride", "Demo Groom")).isFalse();

        assertNames(vendor, null, null);
        verify(userRepository, never()).save(any());
    }

    private User couple(String brideName, String groomName) {
        User user = new User();
        user.setRole(Role.COUPLE);
        user.setCoupleNames(brideName, groomName);
        when(userRepository.findWithLockById(7L)).thenReturn(Optional.of(user));
        return user;
    }

    private static void assertNames(User user, String brideName, String groomName) {
        assertThat(user.getBrideName()).isEqualTo(brideName);
        assertThat(user.getGroomName()).isEqualTo(groomName);
    }
}
