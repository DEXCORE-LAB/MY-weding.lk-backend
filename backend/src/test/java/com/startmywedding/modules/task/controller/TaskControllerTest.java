package com.startmywedding.modules.task.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import com.startmywedding.modules.task.dto.request.TaskRequest;
import com.startmywedding.modules.task.dto.request.TaskStatusRequest;
import com.startmywedding.modules.task.dto.response.TaskResponse;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.task.service.PlanningSetupService;
import com.startmywedding.modules.task.service.TaskService;

// Real security rules and validation, mocked services, no database
@WebMvcTest(TaskController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
class TaskControllerTest {

    // Test-only key
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktdGVzdC1vbmx5LXNlY3JldC1rZXk=";
    private static final String URL = "/api/v1/couple/tasks";
    private static final long COUPLE_ID = 7L;
    private static final String BODY = "{\"title\":\"Book a henna artist\"}";
    private static final String STATUS_BODY = "{\"status\":\"COMPLETED\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private TaskService taskService;

    @MockitoBean
    private PlanningSetupService planningSetupService;

    static Stream<MockHttpServletRequestBuilder> allEndpoints() {
        return Stream.of(
                get(URL),
                get(URL + "/12"),
                post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY),
                put(URL + "/12").contentType(MediaType.APPLICATION_JSON).content(BODY),
                patch(URL + "/12/status").contentType(MediaType.APPLICATION_JSON).content(STATUS_BODY),
                delete(URL + "/12"));
    }

    // ---- Who may use it ----

    @ParameterizedTest
    @MethodSource("allEndpoints")
    void anonymousGets401(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(taskService, planningSetupService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void otherRolesGet403(Role role) throws Exception {
        for (MockHttpServletRequestBuilder request : allEndpoints().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(taskService, planningSetupService);
    }

    // ---- Status codes and the defaults-first rule ----

    @Test
    void listCreatesTheDefaultsFirst() throws Exception {
        when(taskService.list(COUPLE_ID, TaskStatus.COMPLETED)).thenReturn(List.of(response()));

        mockMvc.perform(get(URL).param("status", "COMPLETED").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(12))
                .andExpect(jsonPath("$[0].status").value("NO_VENDOR"));

        InOrder order = inOrder(planningSetupService, taskService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(taskService).list(COUPLE_ID, TaskStatus.COMPLETED);
    }

    @Test
    void createAnswers201() throws Exception {
        when(taskService.create(eq(COUPLE_ID), any(TaskRequest.class))).thenReturn(response());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Book a henna artist"));

        InOrder order = inOrder(planningSetupService, taskService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(taskService).create(eq(COUPLE_ID), any(TaskRequest.class));
    }

    @Test
    void deleteAnswers204WithoutBody() throws Exception {
        mockMvc.perform(delete(URL + "/12").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        InOrder order = inOrder(planningSetupService, taskService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(taskService).delete(COUPLE_ID, 12L);
    }

    @Test
    void unknownStatusIs400() throws Exception {
        mockMvc.perform(get(URL).param("status", "NOPE").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'status'"));
        verifyNoInteractions(taskService);
    }

    // ---- Validation ----

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("{}", "title"),
                Arguments.of("{\"title\":\"   \"}", "title"),
                Arguments.of("{\"title\":\"" + "x".repeat(121) + "\"}", "title"),
                Arguments.of("{\"title\":\"Cake\",\"estimatedCost\":-1}", "estimatedCost"),
                Arguments.of("{\"title\":\"Cake\",\"estimatedCost\":10.555}", "estimatedCost"),
                Arguments.of("{\"title\":\"Cake\",\"estimatedCost\":12345678901}", "estimatedCost"),
                Arguments.of("{\"title\":\"Cake\",\"displayOrder\":-1}", "displayOrder"),
                Arguments.of("{\"title\":\"Cake\",\"displayOrder\":10001}", "displayOrder"));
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
        verifyNoInteractions(taskService);
    }

    // ---- Status change ----

    @Test
    void changeStatusCreatesTheDefaultsFirst() throws Exception {
        when(taskService.changeStatus(eq(COUPLE_ID), eq(12L), any(TaskStatusRequest.class))).thenReturn(response());

        mockMvc.perform(patch(URL + "/12/status").contentType(MediaType.APPLICATION_JSON).content(STATUS_BODY)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12));

        InOrder order = inOrder(planningSetupService, taskService);
        order.verify(planningSetupService).ensureDefaults(COUPLE_ID);
        order.verify(taskService).changeStatus(eq(COUPLE_ID), eq(12L), any(TaskStatusRequest.class));
    }

    static Stream<Arguments> invalidStatusBodies() {
        return Stream.of(
                Arguments.of("{}", "status"),
                Arguments.of("{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"" + "x".repeat(121) + "\"}",
                        "externalVendorName"),
                Arguments.of("{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"A\",\"externalVendorContact\":\""
                        + "1".repeat(121) + "\"}", "externalVendorContact"),
                Arguments.of("{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"A\",\"externalPrice\":-1}",
                        "externalPrice"),
                Arguments.of("{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"A\",\"externalPrice\":1.005}",
                        "externalPrice"));
    }

    @ParameterizedTest
    @MethodSource("invalidStatusBodies")
    void invalidStatusBodyIs400(String body, String field) throws Exception {
        mockMvc.perform(patch(URL + "/12/status").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(taskService);
    }

    @Test
    void unknownStatusValueInBodyIs400() throws Exception {
        mockMvc.perform(patch(URL + "/12/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"FOO\"}").header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(taskService);
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"title\":")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(taskService);
    }

    @Test
    void badDueDateIs400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Cake\",\"dueDate\":\"31-12-2027\"}")
                        .header(HttpHeaders.AUTHORIZATION, couple()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(taskService);
    }

    private static TaskResponse response() {
        return new TaskResponse(12L, "Book a henna artist", null, null, TaskStatus.NO_VENDOR, null, null,
                null, null, null, null, null, 26, false);
    }

    private String couple() {
        return "Bearer " + jwtService.generateAccessToken(COUPLE_ID, "couple@example.com", Role.COUPLE);
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
