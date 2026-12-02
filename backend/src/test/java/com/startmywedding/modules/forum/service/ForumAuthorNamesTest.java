package com.startmywedding.modules.forum.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.forum.service.ForumAuthorNames.AuthorName;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// Plain JUnit; the vendor service is a mock
class ForumAuthorNamesTest {

    private VendorQueryService vendorQueryService;
    private ForumAuthorNames authorNames;

    @BeforeEach
    void setUp() {
        vendorQueryService = mock(VendorQueryService.class);
        authorNames = new ForumAuthorNames(vendorQueryService);
    }

    @Test
    void coupleKeepsTheirUserNameWithoutAVendorLookup() {
        AuthorName name = authorNames.resolve(account(1L, Role.COUPLE, "Nadeesha & Kasun"));

        assertThat(name).isEqualTo(new AuthorName("Nadeesha & Kasun", false));
        verifyNoInteractions(vendorQueryService);
    }

    @Test
    void vendorShowsTheBusinessName() {
        when(vendorQueryService.findBusinessNameByUserId(12L)).thenReturn(Optional.of("Spice Garden Caterers"));

        AuthorName name = authorNames.resolve(account(12L, Role.VENDOR, "Demo Vendor 12"));

        assertThat(name).isEqualTo(new AuthorName("Spice Garden Caterers", false));
    }

    @Test
    void vendorWithoutABusinessProfileFallsBackToTheUserName() {
        when(vendorQueryService.findBusinessNameByUserId(12L)).thenReturn(Optional.empty());

        AuthorName name = authorNames.resolve(account(12L, Role.VENDOR, "Demo Vendor 12"));

        assertThat(name).isEqualTo(new AuthorName("Demo Vendor 12", true));
    }

    @Test
    void blankBusinessNameAlsoFallsBack() {
        when(vendorQueryService.findBusinessNameByUserId(12L)).thenReturn(Optional.of("  "));

        AuthorName name = authorNames.resolve(account(12L, Role.VENDOR, "Demo Vendor 12"));

        assertThat(name).isEqualTo(new AuthorName("Demo Vendor 12", true));
    }

    private static UserAccount account(Long id, Role role, String fullName) {
        return new UserAccount(id, "user" + id + "@example.com", "not-a-real-hash", role, fullName, true);
    }
}
