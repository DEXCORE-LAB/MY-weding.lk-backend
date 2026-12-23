package com.startmywedding.modules.support.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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

import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.support.dto.response.AdminTicketDetailResponse;
import com.startmywedding.modules.support.dto.response.AdminTicketSummaryResponse;
import com.startmywedding.modules.support.dto.response.SupportMessageResponse;
import com.startmywedding.modules.support.entity.SupportCategory;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.service.SupportAdminService;

// Real security rules and validation, mocked service, no database
@WebMvcTest(SupportAdminController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + SupportTicketControllerTest.TEST_SECRET)
class SupportAdminControllerTest {

    private static final String URL = "/api/v1/admin/support/tickets";
    private static final long ADMIN_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    private static final String MESSAGE = "{\"message\":\"Please try again\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SupportAdminService adminService;

    private static List<MockHttpServletRequestBuilder> allEndpoints() {
        return List.of(
                get(URL),
                get(URL + "/12"),
                post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON).content(MESSAGE),
                post(URL + "/12/close"));
    }

    @Test
    void anonymousGets401() throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints()) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(adminService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "VENDOR" })
    void couplesAndVendorsGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(adminService);
    }

    @Test
    void adminFiltersTheList() throws Exception {
        when(adminService.list(SupportTicketStatus.OPEN, 0, 20)).thenReturn(new PageResponse<>(
                List.of(new AdminTicketSummaryResponse(12L, "Nimali & Kasun", Role.COUPLE, SupportCategory.ACCOUNT,
                        "Phone number", SupportTicketStatus.OPEN, NOW, NOW)),
                0, 20, 1, 1, true));

        mockMvc.perform(get(URL).param("status", "OPEN").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(12))
                .andExpect(jsonPath("$.content[0].userName").value("Nimali & Kasun"))
                .andExpect(jsonPath("$.content[0].userRole").value("COUPLE"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void noStatusMeansAll() throws Exception {
        mockMvc.perform(get(URL).param("page", "2").param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk());
        verify(adminService).list(null, 2, 5);
    }

    @ParameterizedTest
    @ValueSource(strings = { "status=PENDING", "page=-1", "size=0", "size=51" })
    void badParametersAre400(String query) throws Exception {
        mockMvc.perform(get(URL + "?" + query).header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(adminService);
    }

    @Test
    void replyIsCreated() throws Exception {
        when(adminService.reply(ADMIN_ID, 12L, "Please try again")).thenReturn(new AdminTicketDetailResponse(12L,
                "Nimali & Kasun", Role.COUPLE, SupportCategory.ACCOUNT, "Phone number",
                SupportTicketStatus.ANSWERED, NOW, NOW,
                List.of(new SupportMessageResponse(31L, true, "Please try again", NOW))));

        mockMvc.perform(post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON).content(MESSAGE)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.messages[0].fromSupport").value(true));
    }

    @Test
    void tooLongReplyIs400() throws Exception {
        mockMvc.perform(post(URL + "/12/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + "a".repeat(2001) + "\"}")
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("message"));
        verifyNoInteractions(adminService);
    }

    @Test
    void closeIs200() throws Exception {
        mockMvc.perform(post(URL + "/12/close").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk());
        verify(adminService).close(ADMIN_ID, 12L);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(ADMIN_ID, "user@example.com", role);
    }
}
