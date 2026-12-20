package com.startmywedding.modules.user.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.startmywedding.common.security.Role;

// Couple names on the entity, no database (the CHECK is tested in CoupleSignupMigrationTest)
class UserCoupleNamesTest {

    @Test
    void coupleGetsNames() {
        User user = new User();
        user.setRole(Role.COUPLE);

        user.setCoupleNames("Nimali", "Kasun");

        assertThat(user.getBrideName()).isEqualTo("Nimali");
        assertThat(user.getGroomName()).isEqualTo("Kasun");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesCannotHaveNames(Role role) {
        User user = new User();
        user.setRole(role);

        assertThatThrownBy(() -> user.setCoupleNames("Nimali", "Kasun"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(user.getBrideName()).isNull();
    }
}
