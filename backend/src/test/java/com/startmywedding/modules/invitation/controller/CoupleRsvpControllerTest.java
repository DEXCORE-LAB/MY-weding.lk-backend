package com.startmywedding.modules.invitation.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;
import com.startmywedding.modules.invitation.dto.response.HouseholdRsvpResponse;
import com.startmywedding.modules.invitation.service.CoupleRsvpService;

// Real security rules, mocked service, no database
@WebMvcTest(CoupleRsvpController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + InvitationControllerTest.TEST_SECRET)
class CoupleRsvpControllerTest {

    private static final String URL = "/api/v1/couple/rsvps";
    private static final long COUPLE_ID = 7L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CoupleRsvpService coupleRsvpService;

    @Test
    void anonymousGets401() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(coupleRsvpService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(role))).andExpect(status().isForbidden());
        verifyNoInteractions(coupleRsvpService);
    }

    @Test
    void coupleGetsTheirHouseholds() throws Exception {
        when(coupleRsvpService.list(COUPLE_ID)).thenReturn(List.of(new HouseholdRsvpResponse(5L, "Perera family",
                HouseholdType.HOUSEHOLD, true, LocalDate.of(2027, 2, 1), Instant.parse("2026-12-22T09:30:00Z"), "See you there!",
                List.of(new HouseholdRsvpResponse.Guest(1L, "Nimal", RsvpStatus.ACCEPTED, RsvpUpdatedBy.GUEST)))));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].householdId").value(5))
                .andExpect(jsonPath("$[0].hasLink").value(true))
                .andExpect(jsonPath("$[0].deadline").value("2027-02-01"))
                .andExpect(jsonPath("$[0].lastRespondedAt").value("2026-12-22T09:30:00Z"))
                .andExpect(jsonPath("$[0].message").value("See you there!"))
                .andExpect(jsonPath("$[0].guests[0].rsvpStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].guests[0].rsvpUpdatedBy").value("GUEST"));
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "user@example.com", role);
    }
}
