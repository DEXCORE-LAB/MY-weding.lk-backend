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

import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.task.dto.request.BudgetCategoryCreateRequest;
import com.startmywedding.modules.task.dto.request.BudgetCategoryUpdateRequest;
import com.startmywedding.modules.task.dto.response.BudgetCategoryResponse;
import com.startmywedding.modules.task.service.BudgetCategoryService;
import com.startmywedding.modules.task.service.PlanningSetupService;

// Real security rules and validation, mocked services, no database
@WebMvcTest(BudgetCategoryController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
class BudgetCategoryControllerTest {

    private static final String URL = "/api/v1/couple/budget/categories";
    private static final long COUPLE_ID = 7L;
    private static final String CREATE_BODY = "{\"name\":\"Henna\"}";
    private static final String UPDATE_BODY = "{\"name\":\"Henna\",\"plannedAmount\":30000}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private BudgetCategoryService categoryService;

    @MockitoBean
    private PlanningSetupService planningSetupService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(
                get(URL),
                post(URL).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY),
                put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY),
                delete(URL + "/12"));
    }

    // ---- Who may use it ----

    @ParameterizedTest
    @MethodSource("allEndpoints")
    void anonymousGets401(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(categoryService, planningSetupService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(categoryService, planningSetupService);
    }

    // ---- Status codes and the defaults-first rule ----

    @Test
    void listCreatesTheDefaultsFirst() throws Exception {
        when(categoryService.list(COUPLE_ID)).thenReturn(List.of(response()));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(12))
                .andExpect(jsonPath("$[0].name").value("Henna"))
                .andExpect(jsonPath("$[0].plannedAmount").value(30000))
                .andExpect(jsonPath("$[0].displayOrder").value(14));

        InOrder order = inOrder(planningSetupService, categoryService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(categoryService).list(COUPLE_ID);
    }

    @Test
    void createAnswers201AfterTheDefaults() throws Exception {
        when(categoryService.create(eq(COUPLE_ID), any(BudgetCategoryCreateRequest.class))).thenReturn(response());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Henna"));

        InOrder order = inOrder(planningSetupService, categoryService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(categoryService).create(eq(COUPLE_ID), any(BudgetCategoryCreateRequest.class));
    }

    @Test
    void updateAnswers200AfterTheDefaults() throws Exception {
        when(categoryService.update(eq(COUPLE_ID), eq(12L), any(BudgetCategoryUpdateRequest.class)))
                .thenReturn(response());

        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12));

        InOrder order = inOrder(planningSetupService, categoryService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(categoryService).update(eq(COUPLE_ID), eq(12L), any(BudgetCategoryUpdateRequest.class));
    }

    @Test
    void deleteAnswers204WithoutBody() throws Exception {
        mockMvc.perform(delete(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        InOrder order = inOrder(planningSetupService, categoryService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(categoryService).delete(COUPLE_ID, 12L);
    }

    // ---- Validation ----

    // Rules shared by POST and PUT (PUT bodies get a valid plannedAmount added when missing)
    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("{}", "name"),
                Arguments.of("{\"name\":\"   \"}", "name"),
                Arguments.of("{\"name\":\"" + "x".repeat(61) + "\"}", "name"),
                Arguments.of("{\"name\":\"Henna\",\"plannedAmount\":-1}", "plannedAmount"),
                Arguments.of("{\"name\":\"Henna\",\"plannedAmount\":10.555}", "plannedAmount"),
                Arguments.of("{\"name\":\"Henna\",\"plannedAmount\":12345678901}", "plannedAmount"),
                Arguments.of("{\"name\":\"Henna\",\"displayOrder\":-1}", "displayOrder"),
                Arguments.of("{\"name\":\"Henna\",\"displayOrder\":10001}", "displayOrder"));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidBodyOnCreateAndUpdateIs400(String body, String field) throws Exception {
        String updateBody = body.contains("plannedAmount") ? body
                : body.replaceFirst("\\{", "{\"plannedAmount\":0,").replace(",}", "}");
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(updateBody)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(categoryService);
    }

    @Test
    void plannedAmountIsRequiredOnUpdateOnly() throws Exception {
        mockMvc.perform(put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("plannedAmount"));
        verifyNoInteractions(categoryService);

        when(categoryService.create(eq(COUPLE_ID), any(BudgetCategoryCreateRequest.class))).thenReturn(response());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated());
    }

    @Test
    void sixtyCharactersAreFine() throws Exception {
        when(categoryService.create(eq(COUPLE_ID), any(BudgetCategoryCreateRequest.class))).thenReturn(response());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + "x".repeat(60) + "\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated());
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(categoryService);
    }

    @Test
    void nonNumericIdIs400() throws Exception {
        mockMvc.perform(delete(URL + "/abc").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(categoryService);
    }

    private static BudgetCategoryResponse response() {
        return new BudgetCategoryResponse(12L, "Henna", new BigDecimal("30000.00"), 14);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
