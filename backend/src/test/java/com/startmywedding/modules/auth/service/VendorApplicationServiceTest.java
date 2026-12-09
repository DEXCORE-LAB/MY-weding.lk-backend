package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;

// The SMW-96 API with mocked services. No database.
class VendorApplicationServiceTest {

    private static final String TOKEN = "raw-application-token";

    private final VendorApplicationTokenService tokenService = mock(VendorApplicationTokenService.class);
    private final UserService userService = mock(UserService.class);
    private final VendorAccountService vendorAccountService = mock(VendorAccountService.class);
    private final VendorApplicationService service =
            new VendorApplicationService(tokenService, userService, vendorAccountService);

    @Test
    void requireApplicantReturnsTheVendorAndUsesNothing() {
        openTokenFor(vendor(true, VendorAccountStatus.APPLICATION_NOT_SUBMITTED));

        assertThat(service.requireApplicant(TOKEN)).isEqualTo(2L);

        verify(tokenService, never()).consume(any());
        verify(vendorAccountService, never()).submitApplication(anyLong());
    }

    @Test
    void submitUsesTheTokenAndMovesTheVendorToReview() {
        openTokenFor(vendor(true, VendorAccountStatus.APPLICATION_NOT_SUBMITTED));
        when(tokenService.consume(TOKEN)).thenReturn(Optional.of(2L));

        assertThat(service.submitApplication(TOKEN)).isEqualTo(2L);

        verify(vendorAccountService).submitApplication(2L);
    }

    @Test
    void unknownUsedOrExpiredTokenIs401() {
        when(tokenService.findOpenUserId(any())).thenReturn(Optional.empty());

        assertInvalid(() -> service.requireApplicant(TOKEN));
        assertInvalid(() -> service.submitApplication(TOKEN));
        assertInvalid(() -> service.submitApplication(null));
        verify(vendorAccountService, never()).submitApplication(anyLong());
    }

    @Test
    void wrongAccountIs401AndTheTokenIsNotUsedUp() {
        UserAccount[] wrong = {
                vendor(false, VendorAccountStatus.APPLICATION_NOT_SUBMITTED),
                vendor(true, VendorAccountStatus.EMAIL_NOT_VERIFIED),
                vendor(true, VendorAccountStatus.PENDING_REVIEW),
                vendor(true, VendorAccountStatus.APPROVED),
                vendor(true, VendorAccountStatus.REJECTED),
                new UserAccount(2L, "couple@example.com", "hash", Role.COUPLE, "Nimal Perera", true) };
        for (UserAccount account : wrong) {
            openTokenFor(account);

            assertInvalid(() -> service.requireApplicant(TOKEN));
            assertInvalid(() -> service.submitApplication(TOKEN));
        }
        verify(tokenService, never()).consume(any());
        verify(vendorAccountService, never()).submitApplication(anyLong());
    }

    @Test
    void deletedUserIs401() {
        when(tokenService.findOpenUserId(TOKEN)).thenReturn(Optional.of(2L));
        when(userService.findAccountById(2L)).thenReturn(Optional.empty());

        assertInvalid(() -> service.requireApplicant(TOKEN));
    }

    @Test
    void parallelSubmitThatLosesTheRaceIs401AndMovesNothing() {
        openTokenFor(vendor(true, VendorAccountStatus.APPLICATION_NOT_SUBMITTED));
        // The other request used the token between our check and our update
        when(tokenService.consume(TOKEN)).thenReturn(Optional.empty());

        assertInvalid(() -> service.submitApplication(TOKEN));
        verify(vendorAccountService, never()).submitApplication(anyLong());
    }

    private void openTokenFor(UserAccount account) {
        when(tokenService.findOpenUserId(TOKEN)).thenReturn(Optional.of(account.id()));
        when(userService.findAccountById(account.id())).thenReturn(Optional.of(account));
    }

    private static UserAccount vendor(boolean active, VendorAccountStatus status) {
        return new UserAccount(2L, "vendor@example.com", "hash", Role.VENDOR, "Saman Studio", active, status);
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid or expired application token");
    }
}
