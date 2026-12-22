package com.startmywedding.modules.task.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.task.dto.request.WeddingDetailsRequest;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.exception.WeddingDetailsFieldException;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.vendor.entity.District;

// Real security rules, validation and error JSON, mocked service, no database
@WebMvcTest(WeddingDetailsController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
class WeddingDetailsControllerTest {

    private static final String URL = "/api/v1/couple/wedding";
    private static final long COUPLE_ID = 7L;
    private static final String BODY =
            "{\"weddingDate\":\"2027-03-14\",\"venueName\":\"Cinnamon Grand\",\"district\":\"COLOMBO\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private WeddingDetailsService weddingDetailsService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(get(URL), put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY));
    }

    // ---- Who may use it ----

    @ParameterizedTest
    @MethodSource("allEndpoints")
    void anonymousGets401(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(weddingDetailsService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(weddingDetailsService);
    }

    // ---- GET and PUT ----

    @Test
    void getShowsNullsWhenNothingIsSaved() throws Exception {
        when(weddingDetailsService.get(COUPLE_ID)).thenReturn(new WeddingDetailsResponse(null, null, null));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                // The keys are there with null, not left out
                .andExpect(content().json("{\"weddingDate\":null,\"venueName\":null,\"district\":null}", true));
    }

    @Test
    void putSavesAndReturnsTheValues() throws Exception {
        WeddingDetailsRequest request = new WeddingDetailsRequest(LocalDate.of(2027, 3, 14), "Cinnamon Grand", "COLOMBO");
        when(weddingDetailsService.save(COUPLE_ID, request)).thenReturn(
                new WeddingDetailsResponse(LocalDate.of(2027, 3, 14), "Cinnamon Grand", District.COLOMBO));

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weddingDate").value("2027-03-14"))
                .andExpect(jsonPath("$.venueName").value("Cinnamon Grand"))
                .andExpect(jsonPath("$.district").value("COLOMBO"));
        verify(weddingDetailsService).save(COUPLE_ID, request);
    }

    // ---- Errors ----

    @Test
    void pastDateFromTheServiceIsAValidationErrorOnWeddingDate() throws Exception {
        when(weddingDetailsService.save(eq(COUPLE_ID), any()))
                .thenThrow(new WeddingDetailsFieldException("weddingDate", "The wedding date can't be in the past"));

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weddingDate\":\"2020-01-01\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.path").value(URL))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("weddingDate"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("The wedding date can't be in the past"))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void venueOver100CharactersIs400() throws Exception {
        String body = "{\"venueName\":\"" + "a".repeat(101) + "\"}";

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("venueName"));
        verifyNoInteractions(weddingDetailsService);
    }

    @Test
    void notADateIs400() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"weddingDate\":\"14/03/2027\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(weddingDetailsService);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
