package com.startmywedding.modules.support.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.support.dto.request.CreateTicketRequest;
import com.startmywedding.modules.support.dto.response.SupportMessageResponse;
import com.startmywedding.modules.support.dto.response.TicketDetailResponse;
import com.startmywedding.modules.support.entity.SupportCategory;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.service.SupportErrorCodes;
import com.startmywedding.modules.support.service.SupportTicketService;

// Real security rules, validation and error JSON, mocked service, no database
@WebMvcTest(SupportTicketController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + SupportTicketControllerTest.TEST_SECRET)
class SupportTicketControllerTest {

    // Test-only key
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktdGVzdC1vbmx5LXNlY3JldC1rZXk=";
    private static final String URL = "/api/v1/support/tickets";
    private static final long USER_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    private static final String TICKET = body("ACCOUNT", "Phone number", "It won't save");
    private static final String MESSAGE = "{\"message\":\"Any news?\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SupportTicketService ticketService;

    private static List<MockHttpServletRequestBuilder> allEndpoints() {
        return List.of(
                get(URL),
                get(URL + "/12"),
                post(URL).contentType(MediaType.APPLICATION_JSON).content(TICKET),
                post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON).content(MESSAGE),
                post(URL + "/12/close"));
    }

    // ---- Who may use it ----

    @Test
    void anonymousGets401() throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints()) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(ticketService);
    }

    @Test
    void adminGets403() throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }
        verifyNoInteractions(ticketService);
    }

    // ---- Create ----

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "VENDOR" })
    void couplesAndVendorsOpenTickets(Role role) throws Exception {
        CreateTicketRequest request =
                new CreateTicketRequest(SupportCategory.ACCOUNT, "Phone number", "It won't save");
        when(ticketService.create(USER_ID, request)).thenReturn(ticket());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(TICKET)
                        .header(HttpHeaders.AUTHORIZATION, bearer(role)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-23T10:00:00Z"))
                .andExpect(jsonPath("$.messages[0].fromSupport").value(false))
                .andExpect(jsonPath("$.messages[0].message").value("It won't save"));
    }

    static Stream<Arguments> badTickets() {
        return Stream.of(
                Arguments.of("{\"subject\":\"Phone\",\"message\":\"Help\"}", "category"),
                Arguments.of(body("ACCOUNT", "   ", "Help"), "subject"),
                Arguments.of(body("ACCOUNT", "a".repeat(121), "Help"), "subject"),
                Arguments.of(body("ACCOUNT", "Phone", ""), "message"),
                Arguments.of(body("ACCOUNT", "Phone", "a".repeat(2001)), "message"));
    }

    @ParameterizedTest
    @MethodSource("badTickets")
    void badTicketIs400OnItsField(String body, String field) throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(ticketService);
    }

    @Test
    void unknownCategoryIs400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body("BILLING", "Phone", "Help"))
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ticketService);
    }

    @Test
    void theLongestTextsAreAccepted() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content(body("OTHER", "a".repeat(120), "b".repeat(2000)))
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.VENDOR)))
                .andExpect(status().isCreated());
        verify(ticketService).create(anyLong(), any());
    }

    // ---- List, view, message, close ----

    @Test
    void listDefaultsToTenPerPage() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isOk());
        verify(ticketService).list(USER_ID, 0, 10);
    }

    @ParameterizedTest
    @ValueSource(strings = { "page=-1", "size=0", "size=51" })
    void badPagingIs400(String query) throws Exception {
        mockMvc.perform(get(URL + "?" + query).header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ticketService);
    }

    @Test
    void someoneElsesTicketIs404() throws Exception {
        when(ticketService.get(USER_ID, 12L))
                .thenThrow(new ResourceNotFoundException(SupportErrorCodes.TICKET_NOT_FOUND));

        mockMvc.perform(get(URL + "/12").header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ticket not found"));
    }

    @Test
    void messageIsCreated() throws Exception {
        when(ticketService.addMessage(USER_ID, 12L, "Any news?")).thenReturn(ticket());

        mockMvc.perform(post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON).content(MESSAGE)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.VENDOR)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void messageInAClosedTicketIs409() throws Exception {
        when(ticketService.addMessage(USER_ID, 12L, "Any news?")).thenThrow(new DuplicateResourceException(
                SupportErrorCodes.TICKET_CLOSED_MESSAGE, SupportErrorCodes.SUPPORT_TICKET_CLOSED));

        mockMvc.perform(post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON).content(MESSAGE)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPORT_TICKET_CLOSED"));
    }

    @Test
    void blankMessageIs400() throws Exception {
        mockMvc.perform(post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"  \"}")
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("message"));
        verifyNoInteractions(ticketService);
    }

    @Test
    void closeIs200() throws Exception {
        mockMvc.perform(post(URL + "/12/close").header(HttpHeaders.AUTHORIZATION, bearer(Role.COUPLE)))
                .andExpect(status().isOk());
        verify(ticketService).close(USER_ID, 12L);
    }

    private static TicketDetailResponse ticket() {
        return new TicketDetailResponse(12L, SupportCategory.ACCOUNT, "Phone number", SupportTicketStatus.OPEN,
                NOW, NOW, List.of(new SupportMessageResponse(30L, false, "It won't save", NOW)));
    }

    private static String body(String category, String subject, String message) {
        return "{\"category\":\"" + category + "\",\"subject\":\"" + subject + "\",\"message\":\"" + message + "\"}";
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(USER_ID, "user@example.com", role);
    }
}
