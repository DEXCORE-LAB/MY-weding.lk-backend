package com.startmywedding.modules.contact.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.contact.dto.request.ContactMessageRequest;
import com.startmywedding.modules.contact.dto.response.ContactMessageResponse;
import com.startmywedding.modules.contact.service.ContactService;

import tools.jackson.databind.ObjectMapper;

/**
 * HTTP layer of POST /api/v1/contact with the real security rules. ContactService is mocked, no database.
 */
@WebMvcTest(ContactController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + ContactControllerTest.TEST_SECRET)
class ContactControllerTest {

    // Test-only key, never use it outside tests.
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";

    private static final String URL = "/api/v1/contact";
    private static final Instant CREATED_AT = Instant.parse("2026-11-29T07:15:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ContactService contactService;

    // ---- success ----

    @Test
    void validMessageWithoutTokenReturns201WithIdOnly() throws Exception {
        when(contactService.submit(any())).thenReturn(new ContactMessageResponse(7L, CREATED_AT));

        postBody(body("Nimal Perera", "nimal@example.com", "Question about packages", "Do you cover Kandy weddings?"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.createdAt").value("2026-11-29T07:15:00Z"))
                // The visitor's text is not echoed back
                .andExpect(content().string(not(containsString("Nimal"))))
                .andExpect(content().string(not(containsString("Kandy"))))
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void valuesAreTrimmedBeforeTheServiceGetsThem() throws Exception {
        when(contactService.submit(any())).thenReturn(new ContactMessageResponse(1L, CREATED_AT));

        postBody(body("  Nimal Perera  ", " nimal@example.com ", "  Hello  ", "\n  Do you cover Kandy?  \n"))
                .andExpect(status().isCreated());

        ArgumentCaptor<ContactMessageRequest> captor = ArgumentCaptor.forClass(ContactMessageRequest.class);
        verify(contactService).submit(captor.capture());
        ContactMessageRequest received = captor.getValue();
        assertThat(received.name()).isEqualTo("Nimal Perera");
        assertThat(received.email()).isEqualTo("nimal@example.com");
        assertThat(received.subject()).isEqualTo("Hello");
        assertThat(received.message()).isEqualTo("Do you cover Kandy?");
    }

    @Test
    void lineBreaksInsideTheMessageAreAllowed() throws Exception {
        when(contactService.submit(any())).thenReturn(new ContactMessageResponse(1L, CREATED_AT));

        postBody(body("Nimal", "nimal@example.com", "Hello", "First line\nSecond line"))
                .andExpect(status().isCreated());
    }

    @Test
    void lineBreakAtTheEndOfTheSubjectIsTrimmedAway() throws Exception {
        when(contactService.submit(any())).thenReturn(new ContactMessageResponse(1L, CREATED_AT));

        postBody(body("Nimal", "nimal@example.com", "Hello\r\n", "Do you cover Kandy?"))
                .andExpect(status().isCreated());
    }

    // ---- validation (one rule per test) ----

    @Test
    void blankNameReturns400() throws Exception {
        expectFieldError(body("   ", "nimal@example.com", "Hello", "Do you cover Kandy?"), "name");
    }

    @Test
    void missingNameReturns400() throws Exception {
        expectFieldError(body(null, "nimal@example.com", "Hello", "Do you cover Kandy?"), "name");
    }

    @Test
    void tooLongNameReturns400() throws Exception {
        expectFieldError(body("n".repeat(101), "nimal@example.com", "Hello", "Do you cover Kandy?"), "name");
    }

    @Test
    void badEmailReturns400() throws Exception {
        expectFieldError(body("Nimal", "not-an-email", "Hello", "Do you cover Kandy?"), "email");
    }

    @Test
    void tooLongSubjectReturns400() throws Exception {
        expectFieldError(body("Nimal", "nimal@example.com", "s".repeat(151), "Do you cover Kandy?"), "subject");
    }

    @Test
    void subjectWithLineBreakReturns400() throws Exception {
        expectFieldError(body("Nimal", "nimal@example.com", "Hello\r\nBcc: someone@example.com", "Do you cover Kandy?"),
                "subject")
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'subject')].message")
                        .value(hasItems("must not contain line breaks")));
    }

    @Test
    void subjectWithOnlyNewlineInsideReturns400() throws Exception {
        expectFieldError(body("Nimal", "nimal@example.com", "Hello\nWorld", "Do you cover Kandy?"), "subject");
    }

    @Test
    void tooShortMessageReturns400() throws Exception {
        // 9 characters after trimming
        expectFieldError(body("Nimal", "nimal@example.com", "Hello", "  123456789  "), "message");
    }

    @Test
    void tooLongMessageReturns400() throws Exception {
        expectFieldError(body("Nimal", "nimal@example.com", "Hello", "m".repeat(2001)), "message");
    }

    @Test
    void longestAllowedValuesAreAccepted() throws Exception {
        when(contactService.submit(any())).thenReturn(new ContactMessageResponse(1L, CREATED_AT));

        // @Email allows 64 chars before the @ and 63 per domain label, so this is a real 255-char address
        String email = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(58) + ".com";
        assertThat(email).hasSize(255);

        postBody(body("n".repeat(100), email, "s".repeat(150), "m".repeat(2000)))
                .andExpect(status().isCreated());
    }

    @Test
    void tooLongEmailReturns400() throws Exception {
        String email = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(59) + ".com";
        assertThat(email).hasSize(256);

        expectFieldError(body("Nimal", email, "Hello", "Do you cover Kandy?"), "email");
    }

    @Test
    void everyBrokenRuleIsListed() throws Exception {
        postBody(body("", "bad", "", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems("name", "email", "subject", "message")));
        verifyNoInteractions(contactService);
    }

    // ---- security ----

    @Test
    void getIsNotPublic() throws Exception {
        // Only POST is public; GET falls under "everything else needs a login"
        mockMvc.perform(get(URL))
                .andExpect(status().isUnauthorized());
    }

    // ---- helpers ----

    private ResultActions expectFieldError(String json, String field) throws Exception {
        ResultActions result = postBody(json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItems(field)));
        verifyNoInteractions(contactService);
        return result;
    }

    private ResultActions postBody(String json) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    // Built with Jackson so line breaks and quotes are escaped correctly
    private String body(String name, String email, String subject, String message) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("email", email);
        map.put("subject", subject);
        map.put("message", message);
        return objectMapper.writeValueAsString(map);
    }
}
