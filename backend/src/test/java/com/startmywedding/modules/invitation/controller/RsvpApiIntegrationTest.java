package com.startmywedding.modules.invitation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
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

import com.jayway.jsonpath.JsonPath;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.invitation.service.RsvpService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;

/**
 * SMW-113 step 5 on a real MySQL with the real security and services. No JWT anywhere.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest(RsvpController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        RsvpService.class, GuestDirectory.class, UserService.class, WeddingDetailsService.class })
@TestPropertySource(properties = "jwt.secret=" + InvitationControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class RsvpApiIntegrationTest {

    private static final String TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSource dataSource;

    private final List<Long> createdUsers = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;
    private long household;
    private long kamala;
    private long nimal;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertCouple();
        household = insertHousehold(couple, "Perera family");
        kamala = insertGuest(household, "Kamala Perera", "ACCEPTED", "Table 7");
        nimal = insertGuest(household, "Nimal Perera", "PENDING", null);
        jdbc.update("UPDATE guest SET phone = '+94771234567', email = 'nimal@example.com' WHERE id = ?", nimal);
        insertInvitation(household, TOKEN);
    }

    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void getShowsOnlyNamesAndAnswers() throws Exception {
        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdName").value("Perera family"))
                .andExpect(jsonPath("$.guests[*].fullName", contains("Kamala Perera", "Nimal Perera")))
                .andExpect(jsonPath("$.guests[*].rsvpStatus", contains("ACCEPTED", "PENDING")))
                .andExpect(jsonPath("$.guests[1].phone").doesNotExist())
                .andExpect(jsonPath("$.guests[1].email").doesNotExist())
                .andExpect(jsonPath("$.guests[0].tableLabel").doesNotExist())
                .andExpect(jsonPath("$.open").value(true));
    }

    @Test
    void getShowsTheCoupleAndWeddingButNothingPrivate() throws Exception {
        jdbc.update("UPDATE users SET bride_name = 'Nimali', groom_name = 'Kasun', phone = '+94770000001' WHERE id = ?",
                couple);
        insertWedding(couple, "2027-03-14", "Cinnamon Grand");
        // Another couple's details must never show up here
        insertWedding(insertCouple(), "2028-01-01", "Other Hall");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, couple);

        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brideName").value("Nimali"))
                .andExpect(jsonPath("$.groomName").value("Kasun"))
                .andExpect(jsonPath("$.weddingDate").value("2027-03-14"))
                .andExpect(jsonPath("$.venueName").value("Cinnamon Grand"))
                // Exactly these fields: a new one has to be added here on purpose
                .andExpect(jsonPath("$.keys()", containsInAnyOrder("householdName", "guests", "message", "deadline",
                        "open", "brideName", "groomName", "weddingDate", "venueName", "lastRespondedAt")))
                .andExpect(content().string(not(containsString(email))))
                .andExpect(content().string(not(containsString("+94770000001"))));
    }

    @Test
    void coupleWithoutNamesOrWeddingDetailsStillLoadsWithNulls() throws Exception {
        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdName").value("Perera family"))
                .andExpect(jsonPath("$.brideName").value(nullValue()))
                .andExpect(jsonPath("$.groomName").value(nullValue()))
                .andExpect(jsonPath("$.weddingDate").value(nullValue()))
                .andExpect(jsonPath("$.venueName").value(nullValue()))
                .andExpect(jsonPath("$.lastRespondedAt").value(nullValue()));
    }

    @Test
    void putReturnsTheNewReplyTimeAndGetShowsTheSameOne() throws Exception {
        String saved = answer(TOKEN, kamala, "ACCEPTED", nimal, "MAYBE", null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String repliedAt = JsonPath.read(saved, "$.lastRespondedAt");

        assertThat(repliedAt).isNotNull();
        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN))
                .andExpect(jsonPath("$.lastRespondedAt").value(repliedAt));
    }

    @Test
    void answerUpdatesTheGuestsTheTableAndTheInvitation() throws Exception {
        answer(TOKEN, kamala, "DECLINED", nimal, "ACCEPTED", "See you there!")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests[*].rsvpStatus", contains("DECLINED", "ACCEPTED")))
                .andExpect(jsonPath("$.message").value("See you there!"));

        Map<String, Object> k = guestRow(kamala);
        assertThat(k.get("rsvp_status")).isEqualTo("DECLINED");
        assertThat(k.get("rsvp_updated_by")).isEqualTo("GUEST");
        assertThat(k.get("table_label")).isNull();
        assertThat(guestRow(nimal).get("rsvp_updated_by")).isEqualTo("GUEST");
        Map<String, Object> invitation = invitationRow();
        assertThat(invitation.get("rsvp_message")).isEqualTo("See you there!");
        assertThat(invitation.get("first_responded_at")).isNotNull();
        assertThat(invitation.get("last_responded_at")).isNotNull();
        assertThat(invitation.get("status")).isEqualTo("DRAFT");
    }

    @Test
    void changingTheAnswerLaterKeepsTheFirstResponseTime() throws Exception {
        answer(TOKEN, kamala, "ACCEPTED", nimal, "MAYBE", null).andExpect(status().isOk());
        Object first = invitationRow().get("first_responded_at");

        answer(TOKEN, kamala, "ACCEPTED", nimal, "DECLINED", null).andExpect(status().isOk());

        assertThat(invitationRow().get("first_responded_at")).isEqualTo(first);
        assertThat(guestRow(nimal).get("rsvp_status")).isEqualTo("DECLINED");
        // Kamala's answer didn't change, so it's still the couple's and she keeps her table
        assertThat(guestRow(kamala).get("rsvp_updated_by")).isNull();
        assertThat(guestRow(kamala).get("table_label")).isEqualTo("Table 7");
    }

    @Test
    void unknownReplacedOrWrongCaseTokenIs404() throws Exception {
        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN.toLowerCase())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/rsvp/not-a-token")).andExpect(status().isNotFound());

        // "New link" replaced the token: the old one stops working at once
        jdbc.update("UPDATE invitation SET token = ? WHERE household_id = ?",
                "ZyXwVuTsRqPoNmLkJiHgFeDcBa9876543210_-edcba", household);
        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("RSVP link not found"));
        answer(TOKEN, kamala, "DECLINED", nimal, "DECLINED", null).andExpect(status().isNotFound());
        assertThat(guestRow(kamala).get("rsvp_status")).isEqualTo("ACCEPTED");
    }

    @Test
    void afterTheDeadlineGetIsReadOnlyAndPutIs400() throws Exception {
        String yesterday = LocalDate.now(ZoneId.of("Asia/Colombo")).minusDays(1).toString();
        jdbc.update("UPDATE invitation SET rsvp_deadline = ? WHERE household_id = ?", yesterday, household);

        mockMvc.perform(get("/api/v1/rsvp/" + TOKEN)).andExpect(jsonPath("$.open").value(false));
        answer(TOKEN, kamala, "DECLINED", nimal, "DECLINED", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RSVP_CLOSED"));
        assertThat(guestRow(nimal).get("rsvp_status")).isEqualTo("PENDING");
        assertThat(invitationRow().get("last_responded_at")).isNull();
    }

    @Test
    void guestOfAnotherHouseholdIs400AndNothingChanges() throws Exception {
        long otherHousehold = insertHousehold(couple, "Silva family");
        long silva = insertGuest(otherHousehold, "Ruwan Silva", "PENDING", null);

        mockMvc.perform(put("/api/v1/rsvp/" + TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"guestId\":" + kamala + ",\"rsvpStatus\":\"ACCEPTED\"},"
                                + "{\"guestId\":" + nimal + ",\"rsvpStatus\":\"ACCEPTED\"},"
                                + "{\"guestId\":" + silva + ",\"rsvpStatus\":\"DECLINED\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RSVP_UNKNOWN_GUEST"));

        assertThat(guestRow(silva).get("rsvp_status")).isEqualTo("PENDING");
        assertThat(guestRow(nimal).get("rsvp_status")).isEqualTo("PENDING");
    }

    @Test
    void missingGuestIs400Incomplete() throws Exception {
        mockMvc.perform(put("/api/v1/rsvp/" + TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"guestId\":" + nimal + ",\"rsvpStatus\":\"ACCEPTED\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RSVP_ANSWERS_INCOMPLETE"));
        assertThat(guestRow(nimal).get("rsvp_status")).isEqualTo("PENDING");
    }

    private ResultActions answer(String token, long g1, String s1, long g2, String s2, String message)
            throws Exception {
        String body = "{\"answers\":[{\"guestId\":" + g1 + ",\"rsvpStatus\":\"" + s1 + "\"},"
                + "{\"guestId\":" + g2 + ",\"rsvpStatus\":\"" + s2 + "\"}],\"message\":"
                + (message == null ? "null" : "\"" + message + "\"") + "}";
        return mockMvc.perform(put("/api/v1/rsvp/" + token).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long insertHousehold(Long coupleId, String name) {
        return insert("""
                INSERT INTO household (couple_user_id, name, side, created_at, updated_at)
                VALUES (?, ?, 'BRIDE', now(6), now(6))
                """, coupleId, name);
    }

    private long insertGuest(long householdId, String name, String status, String table) {
        return insert("""
                INSERT INTO guest (household_id, full_name, side, rsvp_status, table_label, created_at, updated_at)
                VALUES (?, ?, 'BRIDE', ?, ?, now(6), now(6))
                """, householdId, name, status, table);
    }

    private void insertInvitation(long householdId, String token) {
        jdbc.update("""
                INSERT INTO invitation (household_id, token, created_at, updated_at)
                VALUES (?, ?, now(6), now(6))
                """, householdId, token);
    }

    private void insertWedding(Long coupleId, String date, String venue) {
        jdbc.update("""
                INSERT INTO wedding_details (couple_user_id, wedding_date, venue_name, created_at, updated_at)
                VALUES (?, ?, ?, now(6), now(6))
                """, coupleId, date, venue);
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

    private Map<String, Object> guestRow(long id) {
        return jdbc.queryForMap("SELECT * FROM guest WHERE id = ?", id);
    }

    private Map<String, Object> invitationRow() {
        return jdbc.queryForMap("SELECT * FROM invitation WHERE household_id = ?", household);
    }
}
