package com.startmywedding.modules.invitation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.invitation.service.InvitationService;

/**
 * SMW-113 step 4 on a real MySQL with the real security and services.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest(InvitationController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        InvitationService.class, GuestDirectory.class })
@TestPropertySource(properties = { "jwt.secret=" + InvitationControllerTest.TEST_SECRET,
        "app.frontend-url=http://frontend.test" })
@Testcontainers(disabledWithoutDocker = true)
class InvitationApiIntegrationTest {

    private static final String LINK_PREFIX = "http://frontend.test/rsvp/";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private DataSource dataSource;

    private final ObjectMapper json = new ObjectMapper();
    private final List<Long> createdUsers = new ArrayList<>();
    private JdbcTemplate jdbc;
    private String token;
    private long household;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        Long couple = insertCouple();
        token = tokenFor(couple);
        household = insertHousehold(couple);
    }

    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void firstLinkCreatesADraftInvitationWithTheTokenFromTheUrl() throws Exception {
        String url = linkFrom(createLink(household).andExpect(status().isOk()));

        assertThat(url).startsWith(LINK_PREFIX);
        Map<String, Object> row = invitationRow(household);
        assertThat(row.get("token")).isEqualTo(url.substring(LINK_PREFIX.length()));
        assertThat(row.get("status")).isEqualTo("DRAFT");
        assertThat(row.get("sent_at")).isNull();
    }

    @Test
    void newLinkReplacesTheTokenInTheSameRowAndGetReturnsIt() throws Exception {
        String first = linkFrom(createLink(household));
        Object rowId = invitationRow(household).get("id");

        String second = linkFrom(createLink(household));

        assertThat(second).isNotEqualTo(first);
        assertThat(invitationRow(household).get("id")).isEqualTo(rowId);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM invitation WHERE token = ?", Integer.class,
                first.substring(LINK_PREFIX.length()))).isZero();
        mockMvc.perform(get(path(household, "rsvp-link")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(second));
    }

    @Test
    void deadlineCanBeSetKeptByANewLinkAndRemoved() throws Exception {
        createLink(household);
        String nextMonth = LocalDate.now(ZoneId.of("Asia/Colombo")).plusMonths(1).toString();

        setDeadline(household, "{\"deadline\":\"" + nextMonth + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline").value(nextMonth));
        createLink(household).andExpect(jsonPath("$.deadline").value(nextMonth));

        setDeadline(household, "{\"deadline\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline").isEmpty());
        assertThat(invitationRow(household).get("rsvp_deadline")).isNull();
    }

    @Test
    void pastDeadlineIs400AndNothingChanges() throws Exception {
        createLink(household);
        String yesterday = LocalDate.now(ZoneId.of("Asia/Colombo")).minusDays(1).toString();

        setDeadline(household, "{\"deadline\":\"" + yesterday + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RSVP_DEADLINE_IN_PAST"));
        assertThat(invitationRow(household).get("rsvp_deadline")).isNull();
    }

    @Test
    void noLinkYetIs404ForGetAndDeadline() throws Exception {
        mockMvc.perform(get(path(household, "rsvp-link")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("RSVP link not found"));
        setDeadline(household, "{\"deadline\":null}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("RSVP link not found"));
    }

    @Test
    void anotherCouplesHouseholdIs404AndItsLinkStaysUnchanged() throws Exception {
        Long other = insertCouple();
        long theirs = insertHousehold(other);
        jdbc.update("""
                INSERT INTO invitation (household_id, token, created_at, updated_at)
                VALUES (?, 'AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde', now(6), now(6))
                """, theirs);
        Map<String, Object> before = invitationRow(theirs);

        createLink(theirs).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Household not found"));
        mockMvc.perform(get(path(theirs, "rsvp-link")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.url").doesNotExist());
        setDeadline(theirs, "{\"deadline\":null}").andExpect(status().isNotFound());

        assertThat(invitationRow(theirs)).isEqualTo(before);
    }

    private ResultActions createLink(long householdId) throws Exception {
        return mockMvc.perform(post(path(householdId, "rsvp-link")).header(HttpHeaders.AUTHORIZATION, token));
    }

    private ResultActions setDeadline(long householdId, String body) throws Exception {
        return mockMvc.perform(put(path(householdId, "rsvp-deadline")).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String linkFrom(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("url").asText();
    }

    private static String path(long householdId, String end) {
        return "/api/v1/couple/households/" + householdId + "/" + end;
    }

    private long insertHousehold(Long coupleId) {
        return insert("""
                INSERT INTO household (couple_user_id, name, side, created_at, updated_at)
                VALUES (?, 'Perera family', 'BRIDE', now(6), now(6))
                """, coupleId);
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

    private String tokenFor(Long userId) {
        return "Bearer " + jwtService.generateAccessToken(userId, "couple" + userId + "@example.com", Role.COUPLE);
    }

    private Map<String, Object> invitationRow(long householdId) {
        return jdbc.queryForMap("SELECT * FROM invitation WHERE household_id = ?", householdId);
    }
}
