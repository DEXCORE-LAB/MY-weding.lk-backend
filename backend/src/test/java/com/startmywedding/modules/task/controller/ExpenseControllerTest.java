package com.startmywedding.modules.task.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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

import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.task.dto.request.ExpenseRequest;
import com.startmywedding.modules.task.dto.response.ExpenseResponse;
import com.startmywedding.modules.task.service.ExpenseService;
import com.startmywedding.modules.task.service.PlanningSetupService;

// Real security rules and validation, mocked services, no database
@WebMvcTest(ExpenseController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
class ExpenseControllerTest {

    private static final String URL = "/api/v1/couple/budget/expenses";
    private static final long COUPLE_ID = 7L;
    private static final String BODY = "{\"budgetCategoryId\":3,\"title\":\"Poruwa items\",\"amount\":12500}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ExpenseService expenseService;

    @MockitoBean
    private PlanningSetupService planningSetupService;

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
        verifyNoInteractions(expenseService, planningSetupService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(expenseService, planningSetupService);
    }

    // ---- Status codes and the defaults-first rule ----

    @Test
    void listCreatesTheDefaultsFirstWithDefaultPaging() throws Exception {
        when(expenseService.list(COUPLE_ID, null, 0, 20))
                .thenReturn(new PageResponse<>(List.of(response()), 0, 20, 1, 1, true));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(12))
                .andExpect(jsonPath("$.content[0].title").value("Poruwa items"))
                .andExpect(jsonPath("$.totalElements").value(1));

        InOrder order = inOrder(planningSetupService, expenseService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(expenseService).list(COUPLE_ID, null, 0, 20);
    }

    @Test
    void listPassesTheFilterAndPaging() throws Exception {
        when(expenseService.list(COUPLE_ID, 3L, 2, 5)).thenReturn(new PageResponse<>(List.of(), 2, 5, 0, 0, true));

        mockMvc.perform(get(URL).param("categoryId", "3").param("page", "2").param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2));
    }

    @Test
    void getCreatesTheDefaultsFirst() throws Exception {
        when(expenseService.get(COUPLE_ID, 12L)).thenReturn(response());

        mockMvc.perform(get(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paidOn").value("2027-02-14"));

        InOrder order = inOrder(planningSetupService, expenseService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(expenseService).get(COUPLE_ID, 12L);
    }

    @Test
    void createAnswers201AfterTheDefaults() throws Exception {
        when(expenseService.create(eq(COUPLE_ID), any(ExpenseRequest.class))).thenReturn(response());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(12500));

        InOrder order = inOrder(planningSetupService, expenseService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(expenseService).create(eq(COUPLE_ID), any(ExpenseRequest.class));
    }

    @Test
    void updateAnswers200AfterTheDefaults() throws Exception {
        when(expenseService.update(eq(COUPLE_ID), eq(12L), any(ExpenseRequest.class))).thenReturn(response());

        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk());

        InOrder order = inOrder(planningSetupService, expenseService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(expenseService).update(eq(COUPLE_ID), eq(12L), any(ExpenseRequest.class));
    }

    @Test
    void deleteAnswers204WithoutBody() throws Exception {
        mockMvc.perform(delete(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        InOrder order = inOrder(planningSetupService, expenseService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(expenseService).delete(COUPLE_ID, 12L);
    }

    // ---- Body validation ----

    static Stream<Arguments> invalidBodies() {
        String ok = "\"budgetCategoryId\":3,\"amount\":100";
        return Stream.of(
                Arguments.of("{" + ok + "}", "title"),
                Arguments.of("{" + ok + ",\"title\":\"   \"}", "title"),
                Arguments.of("{" + ok + ",\"title\":\"" + "x".repeat(121) + "\"}", "title"),
                Arguments.of("{" + ok + ",\"title\":\"Items\",\"note\":\"" + "n".repeat(501) + "\"}", "note"),
                Arguments.of("{\"budgetCategoryId\":3,\"title\":\"Items\"}", "amount"),
                Arguments.of("{\"budgetCategoryId\":3,\"title\":\"Items\",\"amount\":0}", "amount"),
                Arguments.of("{\"budgetCategoryId\":3,\"title\":\"Items\",\"amount\":-5}", "amount"),
                Arguments.of("{\"budgetCategoryId\":3,\"title\":\"Items\",\"amount\":10.555}", "amount"),
                Arguments.of("{\"budgetCategoryId\":3,\"title\":\"Items\",\"amount\":12345678901}", "amount"),
                Arguments.of("{\"title\":\"Items\",\"amount\":100}", "budgetCategoryId"));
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
        verifyNoInteractions(expenseService);
    }

    @Test
    void edgeValuesAreFine() throws Exception {
        when(expenseService.create(eq(COUPLE_ID), any(ExpenseRequest.class))).thenReturn(response());
        String body = "{\"budgetCategoryId\":3,\"title\":\"" + "x".repeat(120) + "\",\"amount\":0.01,"
                + "\"note\":\"" + "n".repeat(500) + "\",\"paidOn\":\"2099-12-31\"}";
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated());
    }

    @Test
    void badDateAndMalformedJsonAre400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"budgetCategoryId\":3,\"title\":\"Items\",\"amount\":100,\"paidOn\":\"14-02-2027\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"title\":")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(expenseService);
    }

    // ---- List parameters ----

    static Stream<Arguments> badListParams() {
        return Stream.of(
                Arguments.of("page", "-1", "page"),
                Arguments.of("size", "0", "size"),
                Arguments.of("size", "51", "size"));
    }

    @ParameterizedTest
    @MethodSource("badListParams")
    void badPageOrSizeIs400(String name, String value, String field) throws Exception {
        mockMvc.perform(get(URL).param(name, value).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(expenseService);
    }

    @Test
    void nonNumericCategoryIdIs400() throws Exception {
        mockMvc.perform(get(URL).param("categoryId", "abc").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'categoryId'"));
        verifyNoInteractions(expenseService);
    }

    private static ExpenseResponse response() {
        return new ExpenseResponse(12L, 3L, "Poruwa items", new BigDecimal("12500.00"), LocalDate.of(2027, 2, 14),
                null);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
