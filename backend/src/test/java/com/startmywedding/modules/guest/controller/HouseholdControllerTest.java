package com.startmywedding.modules.guest.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.dto.request.HouseholdRequest;
import com.startmywedding.modules.guest.dto.response.HouseholdResponse;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.service.GuestErrorCodes;
import com.startmywedding.modules.guest.service.HouseholdService;

// Real security rules and validation, mocked service, no database
@WebMvcTest(HouseholdController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + HouseholdControllerTest.TEST_SECRET)
class HouseholdControllerTest {

    // Test-only key
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktdGVzdC1vbmx5LXNlY3JldC1rZXk=";
    private static final String URL = "/api/v1/couple/households";
    private static final long COUPLE_ID = 7L;
    private static final String BODY = "{\"name\":\"Perera family\",\"side\":\"BRIDE\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private HouseholdService householdService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(
                get(URL),
                get(URL + "/12"),
                post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY),
                put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(BODY),
                delete(URL + "/12"));
    }

    // ---- Who may use it ----

    @ParameterizedTest
    @MethodSource("allEndpoints")
    void anonymousGets401(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(householdService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(householdService);
    }

    // ---- Status codes, and the couple id comes from the token ----

    @Test
    void listReturnsTheCouplesHouseholds() throws Exception {
        when(householdService.list(COUPLE_ID)).thenReturn(List.of(response()));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(12))
                .andExpect(jsonPath("$[0].name").value("Perera family"))
                .andExpect(jsonPath("$[0].type").value("HOUSEHOLD"))
                .andExpect(jsonPath("$[0].side").value("BRIDE"))
                .andExpect(jsonPath("$[0].guestCount").value(3));
    }

    @Test
    void getAnswers200() throws Exception {
        when(householdService.get(COUPLE_ID, 12L)).thenReturn(response());

        mockMvc.perform(get(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12));
    }

    @Test
    void createAnswers201() throws Exception {
        when(householdService.create(eq(COUPLE_ID), any(HouseholdRequest.class))).thenReturn(response());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(12));
        verify(householdService).create(COUPLE_ID,
                new HouseholdRequest("Perera family", GuestSide.BRIDE, null, null, null));
    }

    @Test
    void updateAnswers200() throws Exception {
        when(householdService.update(eq(COUPLE_ID), eq(12L), any(HouseholdRequest.class))).thenReturn(response());

        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk());
    }

    @Test
    void deleteAnswers204WithoutBody() throws Exception {
        mockMvc.perform(delete(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(householdService).delete(COUPLE_ID, 12L);
    }

    @Test
    void notFoundIs404() throws Exception {
        when(householdService.get(COUPLE_ID, 99L))
                .thenThrow(new ResourceNotFoundException(GuestErrorCodes.HOUSEHOLD_NOT_FOUND));

        mockMvc.perform(get(URL + "/99").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Household not found"));
    }

    // ---- Body validation ----

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("{\"side\":\"BRIDE\"}", "name"),
                Arguments.of("{\"name\":\"   \",\"side\":\"BRIDE\"}", "name"),
                Arguments.of("{\"name\":\"" + "x".repeat(101) + "\",\"side\":\"BRIDE\"}", "name"),
                Arguments.of("{\"name\":\"Perera\"}", "side"),
                Arguments.of("{\"name\":\"Perera\",\"side\":\"BRIDE\",\"contactEmail\":\"not-an-email\"}",
                        "contactEmail"),
                Arguments.of("{\"name\":\"Perera\",\"side\":\"BRIDE\",\"contactPhone\":\"077-123\"}",
                        "contactPhone"),
                Arguments.of("{\"name\":\"Perera\",\"side\":\"BRIDE\",\"contactPhone\":\"1234567890123456\"}",
                        "contactPhone"),
                Arguments.of("{\"name\":\"Perera\",\"side\":\"BRIDE\",\"notes\":\"" + "n".repeat(501) + "\"}",
                        "notes"));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidBodyOnCreateAndUpdateIs400(String body, String field) throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(post(URL), put(URL + "/12"))) {
            mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body)
                            .header(HttpHeaders.AUTHORIZATION, couple()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        }
        verifyNoInteractions(householdService);
    }

    @Test
    void unknownSideIsMalformed() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Perera\",\"side\":\"FRIENDS\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(householdService);
    }

    @Test
    void edgeValuesAndBlankOptionalsAreFine() throws Exception {
        when(householdService.create(eq(COUPLE_ID), any(HouseholdRequest.class))).thenReturn(response());
        String body = "{\"name\":\"" + "x".repeat(100) + "\",\"side\":\"BOTH\",\"contactEmail\":\"\","
                + "\"contactPhone\":\"\",\"notes\":\"" + "n".repeat(500) + "\"}";
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Perera\",\"side\":\"GROOM\",\"contactPhone\":\"+94771234567\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated());
    }

    @Test
    void nonNumericIdIs400() throws Exception {
        mockMvc.perform(get(URL + "/abc").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(householdService);
    }

    private static HouseholdResponse response() {
        return new HouseholdResponse(12L, "Perera family", HouseholdType.HOUSEHOLD, GuestSide.BRIDE, null, null, null, 3);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
