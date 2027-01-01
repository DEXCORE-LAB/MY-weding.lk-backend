package com.startmywedding.modules.guest.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.dto.request.SingleGuestRequest;
import com.startmywedding.modules.guest.dto.request.SingleGuestType;
import com.startmywedding.modules.guest.dto.response.SingleGuestResponse;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.service.SingleGuestService;

// Real security rules and validation, mocked service, no database
@WebMvcTest(SingleGuestController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + HouseholdControllerTest.TEST_SECRET)
class SingleGuestControllerTest {

    private static final String URL = "/api/v1/couple/single-guests";
    private static final long COUPLE_ID = 7L;
    private static final String BODY =
            "{\"type\":\"FRIEND\",\"fullName\":\"Kasun Silva\",\"side\":\"GROOM\",\"rsvpStatus\":\"PENDING\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SingleGuestService singleGuestService;

    private static List<MockHttpServletRequestBuilder> bothEndpoints(String body) {
        return List.of(
                post(URL).contentType(MediaType.APPLICATION_JSON).content(body),
                put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void anonymousGets401() throws Exception {
        for (MockHttpServletRequestBuilder request : bothEndpoints(BODY)) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(singleGuestService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : bothEndpoints(BODY)) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(singleGuestService);
    }

    @Test
    void createAnswers201ForTheCoupleInTheToken() throws Exception {
        when(singleGuestService.create(eq(COUPLE_ID), any(SingleGuestRequest.class))).thenReturn(response());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.householdId").value(12))
                .andExpect(jsonPath("$.guestId").value(31))
                .andExpect(jsonPath("$.type").value("FRIEND"));
        verify(singleGuestService).create(COUPLE_ID, new SingleGuestRequest(SingleGuestType.FRIEND, "Kasun Silva",
                GuestSide.GROOM, null, null, null, RsvpStatus.PENDING, null));
    }

    @Test
    void updateAnswers200() throws Exception {
        when(singleGuestService.update(eq(COUPLE_ID), eq(12L), any(SingleGuestRequest.class)))
                .thenReturn(response());

        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdId").value(12));
    }

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of(BODY.replace("\"type\":\"FRIEND\",", ""), "type"),
                Arguments.of(BODY.replace("Kasun Silva", "  "), "fullName"),
                Arguments.of(BODY.replace("Kasun Silva", "x".repeat(101)), "fullName"),
                Arguments.of(BODY.replace("\"side\":\"GROOM\",", ""), "side"),
                Arguments.of(BODY.replace(",\"rsvpStatus\":\"PENDING\"", ""), "rsvpStatus"),
                Arguments.of(BODY.replace("}", ",\"email\":\"not-an-email\"}"), "email"),
                Arguments.of(BODY.replace("}", ",\"phone\":\"077-123\"}"), "phone"),
                Arguments.of(BODY.replace("}", ",\"notes\":\"" + "n".repeat(501) + "\"}"), "notes"),
                Arguments.of(BODY.replace("}", ",\"tableLabel\":\"" + "t".repeat(31) + "\"}"), "tableLabel"));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidBodyIs400(String body, String field) throws Exception {
        for (MockHttpServletRequestBuilder request : bothEndpoints(body)) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        }
        verifyNoInteractions(singleGuestService);
    }

    @Test
    void theTypeCanNeverBeHousehold() throws Exception {
        for (MockHttpServletRequestBuilder request : bothEndpoints(BODY.replace("FRIEND", "HOUSEHOLD"))) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Malformed request body"));
        }
        verifyNoInteractions(singleGuestService);
    }

    private static SingleGuestResponse response() {
        return new SingleGuestResponse(12L, 31L, HouseholdType.FRIEND, "Kasun Silva", GuestSide.GROOM, null, null,
                null, RsvpStatus.PENDING, null, null, null);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "user@example.com", role);
    }
}
