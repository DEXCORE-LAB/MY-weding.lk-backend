package com.startmywedding.modules.task.controller;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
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
import com.startmywedding.modules.task.dto.response.BudgetResponse;
import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse;
import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse.CategorySummary;
import com.startmywedding.modules.task.service.BudgetService;
import com.startmywedding.modules.task.service.BudgetSummaryService;
import com.startmywedding.modules.task.service.PlanningSetupService;

// Real security rules and validation, mocked services, no database
@WebMvcTest(BudgetController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
class BudgetControllerTest {

    private static final String URL = "/api/v1/couple/budget";
    private static final long COUPLE_ID = 7L;
    private static final String BODY = "{\"totalBudget\":2500000.00}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private BudgetService budgetService;

    @MockitoBean
    private BudgetSummaryService budgetSummaryService;

    @MockitoBean
    private PlanningSetupService planningSetupService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(get(URL), put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY), get(URL + "/summary"));
    }

    // ---- Who may use it ----

    @ParameterizedTest
    @MethodSource("allEndpoints")
    void anonymousGets401(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(budgetService, budgetSummaryService, planningSetupService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(budgetService, budgetSummaryService, planningSetupService);
    }

    // ---- Defaults first ----

    @Test
    void getCreatesTheDefaultsFirstAndShowsNullWhenNotSet() throws Exception {
        when(budgetService.get(COUPLE_ID)).thenReturn(new BudgetResponse(null));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                // The key is there with null, not left out
                .andExpect(content().string("{\"totalBudget\":null}"));

        InOrder order = inOrder(planningSetupService, budgetService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(budgetService).get(COUPLE_ID);
    }

    @Test
    void putCreatesTheDefaultsFirst() throws Exception {
        BigDecimal total = new BigDecimal("2500000.00");
        when(budgetService.setTotal(COUPLE_ID, total)).thenReturn(new BudgetResponse(total));

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBudget").value(2500000.00));

        InOrder order = inOrder(planningSetupService, budgetService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(budgetService).setTotal(COUPLE_ID, total);
    }

    // ---- Summary ----

    @Test
    void summaryCreatesTheDefaultsFirstAndKeepsTwoDecimals() throws Exception {
        CategorySummary venue = new CategorySummary(41L, "Venue & reception", money("1500000.00"), money("0.00"),
                money("0.00"), money("1500000.00"));
        when(budgetSummaryService.summary(COUPLE_ID)).thenReturn(new BudgetSummaryResponse(money("1000000.00"),
                money("0.00"), money("0.00"), money("0.00"), money("0.00"), money("1000000.00"), money("1500000.00"),
                money("-500000.00"), false, true, money("0.00"), List.of(venue)));

        String json = mockMvc.perform(get(URL + "/summary").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unallocated").value(-500000.00))
                .andExpect(jsonPath("$.overBudget").value(false))
                .andExpect(jsonPath("$.overAllocated").value(true))
                .andExpect(jsonPath("$.categories[0].name").value("Venue & reception"))
                .andReturn().getResponse().getContentAsString();
        // Zeros are written as 0.00, not 0 or null
        org.assertj.core.api.Assertions.assertThat(json)
                .contains("\"spent\":0.00", "\"uncategorisedCommitted\":0.00", "\"committed\":0.00");

        InOrder order = inOrder(planningSetupService, budgetSummaryService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(budgetSummaryService).summary(COUPLE_ID);
    }

    @Test
    void summaryWithoutATotalHasNullsInTheJson() throws Exception {
        when(budgetSummaryService.summary(COUPLE_ID)).thenReturn(new BudgetSummaryResponse(null, money("0.00"),
                money("0.00"), money("0.00"), money("0.00"), null, money("0.00"), null, false, false, money("0.00"),
                List.of()));

        String json = mockMvc.perform(get(URL + "/summary").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(json)
                .contains("\"totalBudget\":null", "\"remaining\":null", "\"unallocated\":null",
                        "\"overBudget\":false", "\"overAllocated\":false");
    }

    // ---- Validation ----

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"totalBudget\":null}", "{\"totalBudget\":-1}", "{\"totalBudget\":10.555}",
            "{\"totalBudget\":12345678901}" })
    void invalidTotalIs400(String body) throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("totalBudget"));
        verifyNoInteractions(budgetService);
    }

    @Test
    void zeroAndTheLargestValueAreFine() throws Exception {
        for (String body : new String[] { "{\"totalBudget\":0}", "{\"totalBudget\":9999999999.99}" }) {
            mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                            .header(HttpHeaders.AUTHORIZATION, couple()))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"totalBudget\":")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(budgetService);
    }

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
