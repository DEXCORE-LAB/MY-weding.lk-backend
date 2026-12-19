package com.startmywedding.modules.invitation.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.invitation.dto.response.RsvpLinkResponse;
import com.startmywedding.modules.invitation.service.InvitationErrorCodes;
import com.startmywedding.modules.invitation.service.InvitationService;

// Real security rules, mocked service, no database
@WebMvcTest(InvitationController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + InvitationControllerTest.TEST_SECRET)
class InvitationControllerTest {

    // Test-only key
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktdGVzdC1vbmx5LXNlY3JldC1rZXk=";

    private static final String URL = "/api/v1/couple/households/5";
    private static final long COUPLE_ID = 7L;
    private static final RsvpLinkResponse LINK =
            new RsvpLinkResponse("http://localhost:5173/rsvp/AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde", null);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private InvitationService invitationService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(
                post(URL + "/rsvp-link"),
                get(URL + "/rsvp-link"),
                put(URL + "/rsvp-deadline").contentType(MediaType.APPLICATION_JSON).content("{\"deadline\":null}"));
    }

    @ParameterizedTest
    @MethodSource("allEndpoints")
    void anonymousGets401(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(invitationService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(invitationService);
    }

    @Test
    void createLinkAnswers200WithTheUrl() throws Exception {
        when(invitationService.createOrReplaceLink(COUPLE_ID, 5L)).thenReturn(LINK);

        mockMvc.perform(post(URL + "/rsvp-link").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(LINK.url()))
                .andExpect(jsonPath("$.deadline").isEmpty());
    }

    @Test
    void getLinkAnswers200() throws Exception {
        when(invitationService.getLink(COUPLE_ID, 5L)).thenReturn(LINK);

        mockMvc.perform(get(URL + "/rsvp-link").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(LINK.url()));
    }

    @Test
    void noLinkIs404() throws Exception {
        when(invitationService.getLink(COUPLE_ID, 5L))
                .thenThrow(new ResourceNotFoundException(InvitationErrorCodes.RSVP_LINK_NOT_FOUND));

        mockMvc.perform(get(URL + "/rsvp-link").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("RSVP link not found"));
    }

    @Test
    void setDeadlinePassesTheDate() throws Exception {
        when(invitationService.setDeadline(COUPLE_ID, 5L, LocalDate.of(2027, 2, 1)))
                .thenReturn(new RsvpLinkResponse(LINK.url(), LocalDate.of(2027, 2, 1)));

        mockMvc.perform(put(URL + "/rsvp-deadline").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadline\":\"2027-02-01\"}").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline").value("2027-02-01"));
    }

    @Test
    void emptyBodyRemovesTheDeadline() throws Exception {
        when(invitationService.setDeadline(COUPLE_ID, 5L, null)).thenReturn(LINK);

        mockMvc.perform(put(URL + "/rsvp-deadline").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk());
        verify(invitationService).setDeadline(COUPLE_ID, 5L, null);
    }

    @Test
    void pastDeadlineIs400WithCode() throws Exception {
        when(invitationService.setDeadline(any(), any(), any())).thenThrow(new BadRequestException(
                InvitationErrorCodes.DEADLINE_IN_PAST_MESSAGE, InvitationErrorCodes.RSVP_DEADLINE_IN_PAST));

        mockMvc.perform(put(URL + "/rsvp-deadline").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadline\":\"2020-01-01\"}").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RSVP_DEADLINE_IN_PAST"));
    }

    @Test
    void badDateOrNoBodyIs400() throws Exception {
        mockMvc.perform(put(URL + "/rsvp-deadline").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadline\":\"01-02-2027\"}").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        mockMvc.perform(put(URL + "/rsvp-deadline").contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(invitationService);
    }

    @Test
    void nonNumericHouseholdIdIs400() throws Exception {
        mockMvc.perform(get("/api/v1/couple/households/abc/rsvp-link").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(invitationService);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
