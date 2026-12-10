package com.startmywedding.modules.user.entity;

import static com.startmywedding.modules.user.entity.VendorAccountStatus.APPLICATION_NOT_SUBMITTED;
import static com.startmywedding.modules.user.entity.VendorAccountStatus.APPROVED;
import static com.startmywedding.modules.user.entity.VendorAccountStatus.EMAIL_NOT_VERIFIED;
import static com.startmywedding.modules.user.entity.VendorAccountStatus.PENDING_REVIEW;
import static com.startmywedding.modules.user.entity.VendorAccountStatus.REJECTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;

// The vendor status rules, checked for every pair of statuses. No database.
class VendorAccountStatusTest {

    // The agreed moves (SMW-90); everything else must be refused
    private static final Map<VendorAccountStatus, Set<VendorAccountStatus>> ALLOWED = Map.of(
            EMAIL_NOT_VERIFIED, EnumSet.of(APPLICATION_NOT_SUBMITTED, EMAIL_NOT_VERIFIED),
            APPLICATION_NOT_SUBMITTED, EnumSet.of(PENDING_REVIEW, EMAIL_NOT_VERIFIED),
            PENDING_REVIEW, EnumSet.of(APPROVED, REJECTED),
            APPROVED, EnumSet.noneOf(VendorAccountStatus.class),
            REJECTED, EnumSet.of(EMAIL_NOT_VERIFIED));

    @Test
    void everyPairFollowsTheRules() {
        for (VendorAccountStatus from : VendorAccountStatus.values()) {
            for (VendorAccountStatus to : VendorAccountStatus.values()) {
                assertThat(from.canMoveTo(to)).as(from + " -> " + to).isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    void nullIsNeverATarget() {
        assertThat(EMAIL_NOT_VERIFIED.canMoveTo(null)).isFalse();
    }

    @Test
    void newVendorStartsWithEmailNotVerified() {
        User vendor = user(Role.VENDOR);

        vendor.startVendorRegistration();

        assertThat(vendor.getVendorStatus()).isEqualTo(EMAIL_NOT_VERIFIED);
    }

    @Test
    void onlyANewVendorCanStart() {
        User vendor = user(Role.VENDOR);
        vendor.startVendorRegistration();

        assertThatThrownBy(vendor::startVendorRegistration).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(user(Role.COUPLE)::startVendorRegistration).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(user(Role.ADMIN)::startVendorRegistration).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void entityWalksTheHappyPath() {
        User vendor = user(Role.VENDOR);
        vendor.startVendorRegistration();

        vendor.moveVendorStatus(APPLICATION_NOT_SUBMITTED);
        vendor.moveVendorStatus(PENDING_REVIEW);
        vendor.moveVendorStatus(APPROVED);

        assertThat(vendor.getVendorStatus()).isEqualTo(APPROVED);
    }

    @Test
    void entityRefusesAWrongMoveAndKeepsTheStatus() {
        User vendor = user(Role.VENDOR);
        vendor.startVendorRegistration();

        assertThatThrownBy(() -> vendor.moveVendorStatus(APPROVED))
                .isInstanceOf(InvalidVendorStatusTransitionException.class)
                .hasMessage("Vendor account can't move from EMAIL_NOT_VERIFIED to APPROVED");
        assertThat(vendor.getVendorStatus()).isEqualTo(EMAIL_NOT_VERIFIED);
    }

    @Test
    void coupleOrVendorWithoutStatusCantMove() {
        assertThatThrownBy(() -> user(Role.COUPLE).moveVendorStatus(APPLICATION_NOT_SUBMITTED))
                .isInstanceOf(InvalidVendorStatusTransitionException.class)
                .hasMessage("Vendor account can't move from no status to APPLICATION_NOT_SUBMITTED");
        // e.g. a row inserted by hand without a status: fail closed
        assertThatThrownBy(() -> user(Role.VENDOR).moveVendorStatus(APPLICATION_NOT_SUBMITTED))
                .isInstanceOf(InvalidVendorStatusTransitionException.class);
    }

    private static User user(Role role) {
        User user = new User();
        user.setEmail("someone@example.com");
        user.setPasswordHash("hash");
        user.setFullName("Saman Perera");
        user.setRole(role);
        return user;
    }
}
