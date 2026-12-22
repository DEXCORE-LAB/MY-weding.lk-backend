package com.startmywedding.modules.invitation.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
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

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.invitation.dto.request.RsvpAnswerStatus;
import com.startmywedding.modules.invitation.dto.request.RsvpRequest;
import com.startmywedding.modules.invitation.dto.response.RsvpResponse;
import com.startmywedding.modules.invitation.service.InvitationErrorCodes;
import com.startmywedding.modules.invitation.service.RsvpService;

// Real security rules and validation, mocked service, no database. No login anywhere.
@WebMvcTest(RsvpController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + InvitationControllerTest.TEST_SECRET)
class RsvpControllerTest {

    private static final String TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde";
    private static final String URL = "/api/v1/rsvp/" + TOKEN;
    private static final String BODY =
            "{\"answers\":[{\"guestId\":1,\"rsvpStatus\":\"ACCEPTED\"}],\"message\":\"See you there!\"}";
    private static final RsvpResponse RESPONSE = new RsvpResponse("Perera family",
            List.of(new RsvpResponse.Guest(1L, "Nimal Perera", RsvpStatus.ACCEPTED)), "See you there!",
            LocalDate.of(2027, 2, 1), true, "Nimali", "Kasun", LocalDate.of(2027, 3, 14), "Cinnamon Grand",
            Instant.parse("2026-12-22T09:30:00Z"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private RsvpService rsvpService;

    // ---- Public: works without a login ----

    @Test
    void getWorksWithoutAJwtAndShowsOnlyWhatTheGuestNeeds() throws Exception {
        when(rsvpService.view(TOKEN)).thenReturn(RESPONSE);

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdName").value("Perera family"))
                .andExpect(jsonPath("$.guests[0].id").value(1))
                .andExpect(jsonPath("$.guests[0].fullName").value("Nimal Perera"))
                .andExpect(jsonPath("$.guests[0].rsvpStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.guests[0].phone").doesNotExist())
                .andExpect(jsonPath("$.guests[0].tableLabel").doesNotExist())
                .andExpect(jsonPath("$.deadline").value("2027-02-01"))
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.brideName").value("Nimali"))
                .andExpect(jsonPath("$.groomName").value("Kasun"))
                .andExpect(jsonPath("$.weddingDate").value("2027-03-14"))
                .andExpect(jsonPath("$.venueName").value("Cinnamon Grand"))
                .andExpect(jsonPath("$.lastRespondedAt").value("2026-12-22T09:30:00Z"));
    }

    @Test
    void putWorksWithoutAJwt() throws Exception {
        when(rsvpService.answer(eq(TOKEN), any(RsvpRequest.class))).thenReturn(RESPONSE);

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("See you there!"));
        verify(rsvpService).answer(TOKEN, new RsvpRequest(
                List.of(new RsvpRequest.Answer(1L, RsvpAnswerStatus.ACCEPTED)), "See you there!"));
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void anyLoggedInRoleCanUseItToo(Role role) throws Exception {
        when(rsvpService.view(TOKEN)).thenReturn(RESPONSE);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(role))).andExpect(status().isOk());
    }

    @Test
    void invalidJwtCountsAsNoLogin() throws Exception {
        when(rsvpService.view(TOKEN)).thenReturn(RESPONSE);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt")).andExpect(status().isOk());
    }

    // ---- Errors from the service ----

    @Test
    void unknownTokenIs404() throws Exception {
        when(rsvpService.view(TOKEN)).thenThrow(new ResourceNotFoundException(InvitationErrorCodes.RSVP_LINK_NOT_FOUND));

        mockMvc.perform(get(URL))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("RSVP link not found"));
    }

    @Test
    void closedIs400WithCode() throws Exception {
        when(rsvpService.answer(eq(TOKEN), any(RsvpRequest.class))).thenThrow(
                new BadRequestException(InvitationErrorCodes.CLOSED_MESSAGE, InvitationErrorCodes.RSVP_CLOSED));

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RSVP_CLOSED"));
    }

    // ---- Body validation ----

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("{}", "answers"),
                Arguments.of("{\"answers\":[]}", "answers"),
                Arguments.of("{\"answers\":[null]}", "answers[0]"),
                Arguments.of("{\"answers\":[{\"rsvpStatus\":\"ACCEPTED\"}]}", "answers[0].guestId"),
                Arguments.of("{\"answers\":[{\"guestId\":1}]}", "answers[0].rsvpStatus"),
                Arguments.of("{\"answers\":[{\"guestId\":1,\"rsvpStatus\":\"ACCEPTED\"}],\"message\":\""
                        + "m".repeat(501) + "\"}", "message"));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidBodyIs400WithFieldErrors(String body, String field) throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(rsvpService);
    }

    @Test
    void pendingIsNotAnAnswer() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"guestId\":1,\"rsvpStatus\":\"PENDING\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(rsvpService);
    }

    @Test
    void edgeValuesAreFine() throws Exception {
        when(rsvpService.answer(eq(TOKEN), any(RsvpRequest.class))).thenReturn(RESPONSE);

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"guestId\":1,\"rsvpStatus\":\"MAYBE\"}],\"message\":\""
                                + "m".repeat(500) + "\"}"))
                .andExpect(status().isOk());
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
