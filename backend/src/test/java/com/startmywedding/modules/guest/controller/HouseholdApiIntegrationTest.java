package com.startmywedding.modules.guest.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.service.HouseholdService;

/**
 * SMW-113 step 1 on a real MySQL with the real security and service.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest(HouseholdController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        HouseholdService.class })
@TestPropertySource(properties = "jwt.secret=" + HouseholdControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class HouseholdApiIntegrationTest {

    private static final String URL = "/api/v1/couple/households";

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
    private Long couple;
    private String token;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertCouple();
        token = tokenFor(couple);
    }

    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void createGetUpdateAndDelete() throws Exception {
        MvcResult created = mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  Perera family ","side":"BRIDE","contactEmail":"perera@example.com",
                                 "contactPhone":"+94771234567","notes":"From Kandy"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Perera family"))
                .andExpect(jsonPath("$.guestCount").value(0))
                .andReturn();
        long id = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        assertThat(householdRow(id)).containsEntry("couple_user_id", couple);

        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactEmail").value("perera@example.com"))
                .andExpect(jsonPath("$.contactPhone").value("+94771234567"));

        // Full replace: left-out fields are cleared
        mockMvc.perform(put(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Perera family (Kandy)\",\"side\":\"BOTH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.side").value("BOTH"))
                .andExpect(jsonPath("$.contactEmail").doesNotExist());
        Map<String, Object> row = householdRow(id);
        assertThat(row.get("name")).isEqualTo("Perera family (Kandy)");
        assertThat(row.get("contact_email")).isNull();
        assertThat(row.get("notes")).isNull();

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(householdCount(couple)).isZero();
    }

    @Test
    void listIsSortedByNameWithGuestCountsAndOnlyTheCouplesOwn() throws Exception {
        long perera = insertHousehold(couple, "Perera family");
        long fernando = insertHousehold(couple, "Fernando family");
        insertGuest(perera, "Nimal Perera");
        insertGuest(perera, "Kamala Perera");
        insertHousehold(insertCouple(), "Other couple's family");

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].id", contains((int) fernando, (int) perera)))
                .andExpect(jsonPath("$[*].guestCount", contains(0, 2)));
    }

    @Test
    void anotherCouplesHouseholdIs404AndStaysUnchanged() throws Exception {
        long theirs = insertHousehold(insertCouple(), "Silva family");
        Map<String, Object> before = householdRow(theirs);

        mockMvc.perform(get(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Household not found"));
        mockMvc.perform(put(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Taken over\",\"side\":\"GROOM\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());

        assertThat(householdRow(theirs)).isEqualTo(before);
    }

    @Test
    void unknownHouseholdIs404() throws Exception {
        mockMvc.perform(get(URL + "/999999999").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteAlsoDeletesGuestsAndInvitation() throws Exception {
        long id = insertHousehold(couple, "Perera family");
        insertGuest(id, "Nimal Perera");
        jdbc.update("""
                INSERT INTO invitation (household_id, token, created_at, updated_at)
                VALUES (?, 'AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde', now(6), now(6))
                """, id);

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guest WHERE household_id = ?", Integer.class, id))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM invitation WHERE household_id = ?", Integer.class, id))
                .isZero();
    }

    @Test
    void updateKeepsTheGuestsOwnSide() throws Exception {
        long id = insertHousehold(couple, "Perera family");
        long guest = insertGuest(id, "Nimal Perera");

        mockMvc.perform(put(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Perera family\",\"side\":\"GROOM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guestCount").value(1));

        assertThat(jdbc.queryForObject("SELECT side FROM guest WHERE id = ?", String.class, guest)).isEqualTo("BRIDE");
    }

    private long insertHousehold(Long coupleId, String name) {
        return insert("""
                INSERT INTO household (couple_user_id, name, side, created_at, updated_at)
                VALUES (?, ?, 'BRIDE', now(6), now(6))
                """, coupleId, name);
    }

    private long insertGuest(long householdId, String name) {
        return insert("""
                INSERT INTO guest (household_id, full_name, side, created_at, updated_at)
                VALUES (?, ?, 'BRIDE', now(6), now(6))
                """, householdId, name);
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

    private Map<String, Object> householdRow(long id) {
        return jdbc.queryForMap("SELECT * FROM household WHERE id = ?", id);
    }

    private int householdCount(Long coupleId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM household WHERE couple_user_id = ?", Integer.class, coupleId);
    }
}
