package com.startmywedding.modules.invitation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.invitation.service.CoupleRsvpService;
import com.startmywedding.modules.invitation.service.InvitationService;
import com.startmywedding.modules.invitation.service.RsvpService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;

import jakarta.persistence.EntityManagerFactory;

/**
 * SMW-127 on a real MySQL with the real security and services.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest({ CoupleRsvpController.class, InvitationController.class, RsvpController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        CoupleRsvpService.class, InvitationService.class, RsvpService.class, GuestDirectory.class,
        UserService.class, WeddingDetailsService.class })
@TestPropertySource(properties = {
        "jwt.secret=" + InvitationControllerTest.TEST_SECRET,
        "app.frontend-url=http://localhost:5173",
        "spring.jpa.properties.hibernate.generate_statistics=true" })
@Testcontainers(disabledWithoutDocker = true)
class CoupleRsvpApiIntegrationTest {

    private static final String URL = "/api/v1/couple/rsvps";
    private static final String TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private DataSource dataSource;

    private final List<Long> createdUsers = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertCouple();
    }

    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void noHouseholdsIsAnEmptyList() throws Exception {
        list(couple).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void noLinkYetStillShowsTheAnswersTheCoupleEntered() throws Exception {
        long household = insertHousehold(couple, "Perera family");
        insertGuest(household, "Nimal Perera", "PENDING", null);
        insertGuest(household, "Kamala Perera", "DECLINED", "COUPLE");

        list(couple)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].hasLink").value(false))
                .andExpect(jsonPath("$[0].deadline").value(nullValue()))
                .andExpect(jsonPath("$[0].lastRespondedAt").value(nullValue()))
                .andExpect(jsonPath("$[0].message").value(nullValue()))
                .andExpect(jsonPath("$[0].guests[*].fullName", contains("Kamala Perera", "Nimal Perera")))
                .andExpect(jsonPath("$[0].guests[*].rsvpStatus", contains("DECLINED", "PENDING")))
                .andExpect(jsonPath("$[0].guests[*].rsvpUpdatedBy", contains("COUPLE", null)));
    }

    @Test
    void linkWithoutAReplyHasNoReplyTimeOrMessage() throws Exception {
        long household = insertHousehold(couple, "Perera family");
        insertGuest(household, "Nimal Perera", "PENDING", null);
        insertInvitation(household, TOKEN);
        jdbc.update("UPDATE invitation SET rsvp_deadline = '2020-01-31' WHERE household_id = ?", household);

        list(couple)
                .andExpect(jsonPath("$[0].hasLink").value(true))
                // A passed deadline is still returned, so the page can say so
                .andExpect(jsonPath("$[0].deadline").value("2020-01-31"))
                .andExpect(jsonPath("$[0].lastRespondedAt").value(nullValue()))
                .andExpect(jsonPath("$[0].message").value(nullValue()));
    }

    @Test
    void householdWithoutGuestsIsListedWithAnEmptyGuestList() throws Exception {
        insertHousehold(couple, "Empty family");

        list(couple)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].householdName").value("Empty family"))
                .andExpect(jsonPath("$[0].guests", hasSize(0)));
    }

    @Test
    void replacedLinkKeepsTheOldReplyAndMessage() throws Exception {
        long household = insertHousehold(couple, "Perera family");
        long nimal = insertGuest(household, "Nimal Perera", "PENDING", null);
        insertInvitation(household, TOKEN);
        mockMvc.perform(put("/api/v1/rsvp/" + TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"guestId\":" + nimal
                                + ",\"rsvpStatus\":\"ACCEPTED\"}],\"message\":\"See you there!\"}"))
                .andExpect(status().isOk());
        String before = list(couple)
                .andExpect(jsonPath("$[0].lastRespondedAt").value(notNullValue()))
                .andExpect(jsonPath("$[0].guests[0].rsvpUpdatedBy").value("GUEST"))
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(post("/api/v1/couple/households/" + household + "/rsvp-link")
                        .header(HttpHeaders.AUTHORIZATION, bearer(couple)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN)).andExpect(status().isNotFound());
        String after = list(couple)
                .andExpect(jsonPath("$[0].message").value("See you there!"))
                .andExpect(jsonPath("$[0].guests[0].rsvpStatus").value("ACCEPTED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(after).isEqualTo(before);
    }

    @Test
    void messageStaysWhenAGuestIsAddedAfterTheReply() throws Exception {
        long household = insertHousehold(couple, "Perera family");
        long nimal = insertGuest(household, "Nimal Perera", "PENDING", null);
        insertInvitation(household, TOKEN);
        mockMvc.perform(put("/api/v1/rsvp/" + TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"guestId\":" + nimal
                                + ",\"rsvpStatus\":\"ACCEPTED\"}],\"message\":\"See you there!\"}"))
                .andExpect(status().isOk());
        insertGuest(household, "Saman Perera", "PENDING", null);

        list(couple)
                .andExpect(jsonPath("$[0].message").value("See you there!"))
                .andExpect(jsonPath("$[0].guests[*].rsvpStatus", contains("ACCEPTED", "PENDING")));
    }

    @Test
    void anotherCouplesHouseholdsNeverShowUp() throws Exception {
        insertGuest(insertHousehold(couple, "Perera family"), "Nimal Perera", "PENDING", null);
        Long other = insertCouple();
        long theirs = insertHousehold(other, "Silva family");
        insertGuest(theirs, "Ruwan Silva", "ACCEPTED", "COUPLE");
        insertInvitation(theirs, TOKEN);
        jdbc.update("UPDATE invitation SET rsvp_message = 'Private note' WHERE household_id = ?", theirs);

        list(couple)
                .andExpect(jsonPath("$[*].householdName", contains("Perera family")))
                .andExpect(content().string(not(containsString("Silva"))))
                .andExpect(content().string(not(containsString("Private note"))));
        list(other).andExpect(jsonPath("$[*].householdName", contains("Silva family")));
    }

    @Test
    void neverReturnsTheTokenOrContactDetails() throws Exception {
        long household = insertHousehold(couple, "Perera family");
        jdbc.update("UPDATE household SET contact_email = 'home@example.com', contact_phone = '+94770000001', "
                + "notes = 'Our own note' WHERE id = ?", household);
        long nimal = insertGuest(household, "Nimal Perera", "PENDING", null);
        jdbc.update("UPDATE guest SET phone = '+94771234567', email = 'nimal@example.com' WHERE id = ?", nimal);
        insertInvitation(household, TOKEN);

        list(couple)
                // Exactly these fields: a new one has to be added here on purpose
                .andExpect(jsonPath("$[0].keys()", containsInAnyOrder("householdId", "householdName", "type", "hasLink",
                        "deadline", "lastRespondedAt", "message", "guests")))
                .andExpect(jsonPath("$[0].guests[0].keys()",
                        containsInAnyOrder("id", "fullName", "rsvpStatus", "rsvpUpdatedBy")))
                .andExpect(content().string(not(containsString(TOKEN))))
                .andExpect(content().string(not(containsString("example.com"))))
                .andExpect(content().string(not(containsString("+9477"))))
                .andExpect(content().string(not(containsString("Our own note"))));
    }

    @Test
    void manyHouseholdsStillTakeThreeQueries() throws Exception {
        addHouseholds(0, 2);
        long few = queriesFor(2);

        addHouseholds(2, 200);
        long many = queriesFor(200);

        assertThat(few).isEqualTo(3);
        assertThat(many).isEqualTo(3);
    }

    // Each with two guests and a link
    private void addHouseholds(int from, int to) {
        for (int i = from; i < to; i++) {
            long household = insertHousehold(couple, "Family %03d".formatted(i));
            insertGuest(household, "Guest A", "ACCEPTED", "GUEST");
            insertGuest(household, "Guest B", "PENDING", null);
            insertInvitation(household, "%043d".formatted(i));
        }
    }

    private long queriesFor(int households) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        list(couple)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(households)))
                .andExpect(jsonPath("$[0].householdName").value("Family 000"))
                .andExpect(jsonPath("$[" + (households - 1) + "].guests", hasSize(2)))
                .andExpect(jsonPath("$[" + (households - 1) + "].hasLink").value(true));
        return statistics.getPrepareStatementCount();
    }

    private ResultActions list(Long coupleId) throws Exception {
        return mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(coupleId)));
    }

    private String bearer(Long coupleId) {
        return "Bearer " + jwtService.generateAccessToken(coupleId, "couple@example.com", Role.COUPLE);
    }

    private long insertHousehold(Long coupleId, String name) {
        return insert("""
                INSERT INTO household (couple_user_id, name, side, created_at, updated_at)
                VALUES (?, ?, 'BRIDE', now(6), now(6))
                """, coupleId, name);
    }

    private long insertGuest(long householdId, String name, String status, String updatedBy) {
        return insert("""
                INSERT INTO guest (household_id, full_name, side, rsvp_status, rsvp_updated_by, rsvp_updated_at,
                                   created_at, updated_at)
                VALUES (?, ?, 'BRIDE', ?, ?, if(? is null, null, now(6)), now(6), now(6))
                """, householdId, name, status, updatedBy, updatedBy);
    }

    private void insertInvitation(long householdId, String token) {
        jdbc.update("""
                INSERT INTO invitation (household_id, token, created_at, updated_at)
                VALUES (?, ?, now(6), now(6))
                """, householdId, token);
    }

    private Long insertCouple() {
        Long id = insert("""
                INSERT INTO users (email, password_hash, role, full_name, created_at, updated_at)
                VALUES (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test User', now(6), now(6))
                """);
        createdUsers.add(id);
        return id;
    }

    private Long insert(String sql, Object... args) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, new String[] { "id" });
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, key);
        return key.getKey().longValue();
    }
}
