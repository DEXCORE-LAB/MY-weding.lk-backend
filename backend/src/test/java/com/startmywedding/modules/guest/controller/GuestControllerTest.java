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

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.dto.request.GuestRequest;
import com.startmywedding.modules.guest.dto.response.GuestResponse;
import com.startmywedding.modules.guest.dto.response.GuestSummaryResponse;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.service.GuestErrorCodes;
import com.startmywedding.modules.guest.service.GuestService;
import com.startmywedding.modules.guest.service.GuestSettingsService;
import com.startmywedding.modules.guest.service.GuestSummaryService;

// Real security rules and validation, mocked service, no database
@WebMvcTest(GuestController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + HouseholdControllerTest.TEST_SECRET)
class GuestControllerTest {

    private static final String URL = "/api/v1/couple/guests";
    private static final long COUPLE_ID = 7L;
    private static final String BODY =
            "{\"householdId\":5,\"fullName\":\"Nimal Perera\",\"side\":\"BRIDE\",\"rsvpStatus\":\"PENDING\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private GuestService guestService;

    @MockitoBean
    private GuestSummaryService summaryService;

    @MockitoBean
    private GuestSettingsService settingsService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(
                get(URL),
                get(URL + "/summary"),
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
        verifyNoInteractions(guestService, summaryService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(guestService, summaryService);
    }

    // ---- Status codes, and the couple id comes from the token ----

    @Test
    void listUsesDefaultPagingAndNoFilters() throws Exception {
        when(guestService.list(COUPLE_ID, null, null, null, null, 0, 20))
                .thenReturn(new PageResponse<>(List.of(response()), 0, 20, 1, 1, true));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(12))
                .andExpect(jsonPath("$.content[0].householdName").value("Perera family"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void listPassesEveryFilter() throws Exception {
        when(guestService.list(COUPLE_ID, "nimal", GuestSide.GROOM, RsvpStatus.ACCEPTED, 5L, 2, 5))
                .thenReturn(new PageResponse<>(List.of(), 2, 5, 0, 0, true));

        mockMvc.perform(get(URL).param("search", "nimal").param("side", "GROOM").param("rsvpStatus", "ACCEPTED")
                        .param("householdId", "5").param("page", "2").param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2));
    }

    @Test
    void summaryIsNotReadAsAnId() throws Exception {
        when(summaryService.summary(COUPLE_ID)).thenReturn(new GuestSummaryResponse(10, 4, 2, 1, 3, 4, 3, 0, 0, null));

        mockMvc.perform(get(URL + "/summary").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalGuests").value(10))
                .andExpect(jsonPath("$.accepted").value(4))
                .andExpect(jsonPath("$.declined").value(2))
                .andExpect(jsonPath("$.maybe").value(1))
                .andExpect(jsonPath("$.pending").value(3))
                .andExpect(jsonPath("$.peopleComing").value(4))
                .andExpect(jsonPath("$.households").value(3));
        verifyNoInteractions(guestService);
    }

    @Test
    void getAnswers200() throws Exception {
        when(guestService.get(COUPLE_ID, 12L)).thenReturn(response());

        mockMvc.perform(get(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nimal Perera"));
    }

    @Test
    void createAnswers201() throws Exception {
        when(guestService.create(eq(COUPLE_ID), any(GuestRequest.class))).thenReturn(response());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated());
        verify(guestService).create(COUPLE_ID,
                new GuestRequest(5L, "Nimal Perera", null, null, GuestSide.BRIDE, RsvpStatus.PENDING, null));
    }

    @Test
    void updateAnswers200() throws Exception {
        when(guestService.update(eq(COUPLE_ID), eq(12L), any(GuestRequest.class))).thenReturn(response());

        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk());
    }

    @Test
    void deleteAnswers204WithoutBody() throws Exception {
        mockMvc.perform(delete(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(guestService).delete(COUPLE_ID, 12L);
    }

    @Test
    void tableRuleIs400WithCode() throws Exception {
        when(guestService.create(eq(COUPLE_ID), any(GuestRequest.class))).thenThrow(new BadRequestException(
                GuestErrorCodes.TABLE_NEEDS_ACCEPTED_MESSAGE, GuestErrorCodes.GUEST_TABLE_NEEDS_ACCEPTED));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GUEST_TABLE_NEEDS_ACCEPTED"));
    }

    // ---- Body validation ----

    static Stream<Arguments> invalidBodies() {
        String ok = "\"householdId\":5,\"side\":\"BRIDE\",\"rsvpStatus\":\"PENDING\"";
        return Stream.of(
                Arguments.of("{" + ok + "}", "fullName"),
                Arguments.of("{" + ok + ",\"fullName\":\"  \"}", "fullName"),
                Arguments.of("{" + ok + ",\"fullName\":\"" + "x".repeat(101) + "\"}", "fullName"),
                Arguments.of("{" + ok + ",\"fullName\":\"N\",\"phone\":\"12-34\"}", "phone"),
                Arguments.of("{" + ok + ",\"fullName\":\"N\",\"email\":\"nope\"}", "email"),
                Arguments.of("{" + ok + ",\"fullName\":\"N\",\"tableLabel\":\"" + "t".repeat(31) + "\"}", "tableLabel"),
                Arguments.of("{\"side\":\"BRIDE\",\"rsvpStatus\":\"PENDING\",\"fullName\":\"N\"}", "householdId"),
                Arguments.of("{\"householdId\":5,\"rsvpStatus\":\"PENDING\",\"fullName\":\"N\"}", "side"),
                Arguments.of("{\"householdId\":5,\"side\":\"BRIDE\",\"fullName\":\"N\"}", "rsvpStatus"));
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
        verifyNoInteractions(guestService);
    }

    // ---- List parameters ----

    static Stream<Arguments> badListParams() {
        return Stream.of(
                Arguments.of("page", "-1", "Validation failed"),
                Arguments.of("size", "0", "Validation failed"),
                Arguments.of("size", "51", "Validation failed"),
                Arguments.of("search", "s".repeat(101), "Validation failed"),
                Arguments.of("side", "FRIENDS", "Invalid value for parameter 'side'"),
                Arguments.of("rsvpStatus", "YES", "Invalid value for parameter 'rsvpStatus'"),
                Arguments.of("householdId", "abc", "Invalid value for parameter 'householdId'"));
    }

    @ParameterizedTest
    @MethodSource("badListParams")
    void badListParamIs400(String name, String value, String message) throws Exception {
        mockMvc.perform(get(URL).param(name, value).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
        verifyNoInteractions(guestService);
    }

    private static GuestResponse response() {
        return new GuestResponse(12L, 5L, "Perera family", HouseholdType.HOUSEHOLD, "Nimal Perera", null, null, GuestSide.BRIDE,
                RsvpStatus.PENDING, null, null, null);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
