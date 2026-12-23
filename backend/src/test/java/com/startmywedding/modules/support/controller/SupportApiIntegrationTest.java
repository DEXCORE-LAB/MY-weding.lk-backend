package com.startmywedding.modules.support.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.user.service.UserService;

/**
 * SMW-138 on a real MySQL (skipped if Docker isn't running): the migration, who sees which ticket,
 * and the statuses. Every request commits, like in the app.
 */
@WebMvcTest({ SupportTicketController.class, SupportAdminController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, UserService.class })
@TestPropertySource(properties = "jwt.secret=" + SupportTicketControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class SupportApiIntegrationTest {

    private static final String URL = "/api/v1/support/tickets";
    private static final String ADMIN_URL = "/api/v1/admin/support/tickets";
    private static final String ADMIN_NAME = "Secret Admin Name";

    // Data in memory: on a slow disk MySQL's first setup takes longer than the 2-minute limit
    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4").withTmpFs(Map.of("/var/lib/mysql", "rw"));

    // The support services, incl. the package-private SupportConversation
    @TestConfiguration
    @ComponentScan("com.startmywedding.modules.support.service")
    static class SupportServices {
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private DataSource dataSource;

    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private String couple;
    private String otherCouple;
    private String vendor;
    private String admin;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        // Messages cascade. The database lives only for this class.
        jdbc.update("DELETE FROM support_ticket");
        couple = newUser(Role.COUPLE, "Nimali & Kasun");
        otherCouple = newUser(Role.COUPLE, "Other Couple");
        vendor = newUser(Role.VENDOR, "Lotus Owner");
        admin = newUser(Role.ADMIN, ADMIN_NAME);
    }

    // ---- Own tickets only ----

    @Test
    void usersCantOpenEachOthersTickets() throws Exception {
        long ticket = open(couple, "Phone number");

        for (String stranger : new String[] { otherCouple, vendor }) {
            send(get(URL + "/" + ticket), stranger).andExpect(status().isNotFound());
            message(URL, ticket, stranger, "Let me in").andExpect(status().isNotFound());
            send(post(URL + "/" + ticket + "/close"), stranger).andExpect(status().isNotFound());
            send(get(URL), stranger).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        // Nothing changed for the owner
        send(get(URL + "/" + ticket), couple).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.messages.length()").value(1));
    }

    @Test
    void couplesAndVendorsGet403OnTheAdminApi() throws Exception {
        long ticket = open(couple, "Phone number");

        for (String user : new String[] { couple, vendor }) {
            send(get(ADMIN_URL), user).andExpect(status().isForbidden());
            send(get(ADMIN_URL + "/" + ticket), user).andExpect(status().isForbidden());
            message(ADMIN_URL, ticket, user, "Hi").andExpect(status().isForbidden());
            send(post(ADMIN_URL + "/" + ticket + "/close"), user).andExpect(status().isForbidden());
        }
        send(get(URL), admin).andExpect(status().isForbidden());
    }

    // ---- The conversation ----

    @Test
    void statusFollowsWhoWroteLast() throws Exception {
        long ticket = open(vendor, "  Listing  ");

        message(ADMIN_URL, ticket, admin, "Please send the link").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.userName").value("Lotus Owner"))
                .andExpect(jsonPath("$.userRole").value("VENDOR"));
        message(URL, ticket, vendor, "  Here it is  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.subject").value("Listing"))
                .andExpect(jsonPath("$.messages[*].message",
                        contains("First message", "Please send the link", "Here it is")))
                .andExpect(jsonPath("$.messages[*].fromSupport", contains(false, true, false)));
    }

    // LP: the admin's name and id stay out of the user's response
    @Test
    void theUserNeverSeesWhichAdminAnswered() throws Exception {
        long ticket = open(couple, "Phone number");
        message(ADMIN_URL, ticket, admin, "Fixed").andExpect(status().isCreated());

        send(get(URL + "/" + ticket), couple).andExpect(status().isOk())
                .andExpect(content().string(not(containsString(ADMIN_NAME))))
                .andExpect(content().string(not(containsString("sender"))))
                // id, fromSupport, message, createdAt and nothing else
                .andExpect(jsonPath("$.messages[1].length()").value(4))
                .andExpect(jsonPath("$.messages[1].fromSupport").value(true));
    }

    @Test
    void closedIsFinal() throws Exception {
        long ticket = open(couple, "Phone number");

        send(post(URL + "/" + ticket + "/close"), couple).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        // Again, by either side: 200 and still closed
        send(post(URL + "/" + ticket + "/close"), couple).andExpect(status().isOk());
        send(post(ADMIN_URL + "/" + ticket + "/close"), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        message(URL, ticket, couple, "One more thing").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPORT_TICKET_CLOSED"));
        message(ADMIN_URL, ticket, admin, "Too late").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPORT_TICKET_CLOSED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM support_message WHERE ticket_id = ?",
                Integer.class, ticket)).isEqualTo(1);
    }

    // ---- Lists ----

    @Test
    void aNewMessageMovesTheTicketToTheTop() throws Exception {
        long first = open(couple, "First");
        long second = open(couple, "Second");
        send(get(URL), couple).andExpect(jsonPath("$.content[*].id", contains((int) second, (int) first)));

        // Still OPEN afterwards, so only the time changes
        message(URL, first, couple, "Any news?").andExpect(status().isCreated());

        send(get(URL), couple).andExpect(jsonPath("$.content[*].id", contains((int) first, (int) second)));
        send(get(URL + "?page=1&size=1"), couple)
                .andExpect(jsonPath("$.content[*].id", contains((int) second)))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void adminSeesAllTicketsAndFiltersByStatus() throws Exception {
        long open = open(couple, "Open one");
        long answered = open(vendor, "Answered one");
        message(ADMIN_URL, answered, admin, "Done").andExpect(status().isCreated());

        send(get(ADMIN_URL), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("phone"))));
        send(get(ADMIN_URL + "?status=OPEN"), admin)
                .andExpect(jsonPath("$.content[*].id", contains((int) open)))
                .andExpect(jsonPath("$.content[0].userName").value("Nimali & Kasun"));
        // Same request the admin tabs use for their counts
        send(get(ADMIN_URL + "?status=ANSWERED&size=1"), admin)
                .andExpect(jsonPath("$.totalElements").value(1));
        send(get(ADMIN_URL + "?status=CLOSED"), admin)
                .andExpect(jsonPath("$.totalElements").value(0));
        send(get(ADMIN_URL + "/999999"), admin).andExpect(status().isNotFound());
    }

    // ---- helpers ----

    private long open(String token, String subject) throws Exception {
        String body = "{\"category\":\"ACCOUNT\",\"subject\":\"" + subject + "\",\"message\":\"First message\"}";
        String created = send(post(URL).contentType(MediaType.APPLICATION_JSON).content(body), token)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(created).get("id").asLong();
    }

    private ResultActions message(String url, long ticket, String token, String text) throws Exception {
        return send(post(url + "/" + ticket + "/messages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"" + text + "\"}"), token);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, token));
    }

    // Returns the user's Authorization header
    private String newUser(Role role, String fullName) {
        String email = "support-" + UUID.randomUUID() + "@example.com";
        jdbc.update("""
                INSERT INTO users (email, password_hash, full_name, role, status, email_verified, created_at, updated_at)
                VALUES (?, 'not-a-real-hash', ?, ?, 'ACTIVE', TRUE, NOW(6), NOW(6))""",
                email, fullName, role.name());
        Long id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        return "Bearer " + jwtService.generateAccessToken(id, email, role);
    }
}
