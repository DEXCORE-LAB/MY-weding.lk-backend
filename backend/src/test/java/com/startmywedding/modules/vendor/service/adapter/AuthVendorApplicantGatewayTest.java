package com.startmywedding.modules.vendor.service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.modules.auth.service.VendorApplicationService;
import com.startmywedding.modules.vendor.service.VendorApplicationErrorCodes;

// The adapter with LP's service mocked: only the 401 is translated, nothing else.
class AuthVendorApplicantGatewayTest {

    private static final String TOKEN = "raw-token";

    private final VendorApplicationService lpService = mock(VendorApplicationService.class);
    private final AuthVendorApplicantGateway gateway = new AuthVendorApplicantGateway(lpService);

    @Test
    void requireApplicantReturnsTheUserId() {
        when(lpService.requireApplicant(TOKEN)).thenReturn(7L);
        assertThat(gateway.requireApplicant(TOKEN)).isEqualTo(7L);
    }

    @Test
    void submitApplicationReturnsTheUserId() {
        when(lpService.submitApplication(TOKEN)).thenReturn(7L);
        assertThat(gateway.submitApplication(TOKEN)).isEqualTo(7L);
    }

    @Test
    void requireApplicant401GetsOurCodeAndKeepsTheCause() {
        UnauthorizedException original = new UnauthorizedException("Invalid or expired application token");
        when(lpService.requireApplicant(TOKEN)).thenThrow(original);

        assertThatThrownBy(() -> gateway.requireApplicant(TOKEN))
                .isInstanceOfSatisfying(UnauthorizedException.class, ex -> assertTranslated(ex, original));
    }

    @Test
    void submitApplication401GetsOurCodeAndKeepsTheCause() {
        UnauthorizedException original = new UnauthorizedException("Invalid or expired application token");
        when(lpService.submitApplication(TOKEN)).thenThrow(original);

        assertThatThrownBy(() -> gateway.submitApplication(TOKEN))
                .isInstanceOfSatisfying(UnauthorizedException.class, ex -> assertTranslated(ex, original));
    }

    @Test
    void otherErrorsFromRequireApplicantPassThroughUnchanged() {
        IllegalStateException dbDown = new IllegalStateException("database down");
        when(lpService.requireApplicant(TOKEN)).thenThrow(dbDown);

        assertThatThrownBy(() -> gateway.requireApplicant(TOKEN)).isSameAs(dbDown);
    }

    @Test
    void otherErrorsFromSubmitApplicationPassThroughUnchanged() {
        IllegalStateException dbDown = new IllegalStateException("database down");
        when(lpService.submitApplication(TOKEN)).thenThrow(dbDown);

        assertThatThrownBy(() -> gateway.submitApplication(TOKEN)).isSameAs(dbDown);
    }

    private static void assertTranslated(UnauthorizedException ex, UnauthorizedException original) {
        assertThat(ex).isNotSameAs(original);
        assertThat(ex.getCode()).isEqualTo(VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID);
        assertThat(ex.getMessage()).isEqualTo(VendorApplicationErrorCodes.INVALID_TOKEN_MESSAGE);
        assertThat(ex.getCause()).isSameAs(original);
    }
}
