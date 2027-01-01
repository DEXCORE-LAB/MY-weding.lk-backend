package com.startmywedding.modules.guest.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
import com.startmywedding.modules.guest.service.GuestService;
import com.startmywedding.modules.guest.service.GuestSettingsService;
import com.startmywedding.modules.guest.service.GuestSummaryService;

/**
 * SMW-113 steps 2 and 3 on a real MySQL with the real security and service.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest(GuestController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, GuestService.class,
        GuestSummaryService.class, GuestSettingsService.class })
@TestPropertySource(properties = "jwt.secret=" + HouseholdControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class GuestApiIntegrationTest {

    private static final String URL = "/api/v1/couple/guests";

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
    private long perera;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertCouple();
        token = tokenFor(couple);
        perera = insertHousehold(couple, "Perera family");
    }

    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void createGetUpdateAndDelete() throws Exception {
        MvcResult created = create(body(perera, "  Nimal Perera ", "PENDING", null)
                .replace("\"phone\":null", "\"phone\":\"+94771234567\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Nimal Perera"))
                .andExpect(jsonPath("$.householdName").value("Perera family"))
                .andExpect(jsonPath("$.rsvpUpdatedBy").doesNotExist())
                .andReturn();
        long id = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+94771234567"));

        // Full replace: the phone is cleared; the status change is the couple's
        update(id, body(perera, "Nimal Perera", "ACCEPTED", "Table 7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.tableLabel").value("Table 7"))
                .andExpect(jsonPath("$.rsvpUpdatedBy").value("COUPLE"));
        Map<String, Object> row = guestRow(id);
        assertThat(row.get("rsvp_status")).isEqualTo("ACCEPTED");
        assertThat(row.get("rsvp_updated_at")).isNotNull();

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guest WHERE id = ?", Integer.class, id)).isZero();
    }

    @Test
    void guestCanMoveToAnotherOfTheCouplesHouseholds() throws Exception {
        long silva = insertHousehold(couple, "Silva family");
        long id = insertGuest(perera, "Nimal Perera", "BRIDE", "PENDING", null);

        update(id, body(silva, "Nimal Perera", "PENDING", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdId").value(silva))
                .andExpect(jsonPath("$.householdName").value("Silva family"));
    }

    @Test
    void anotherCouplesGuestIs404AndStaysUnchanged() throws Exception {
        Long other = insertCouple();
        long theirHousehold = insertHousehold(other, "Their family");
        long theirs = insertGuest(theirHousehold, "Their guest", "GROOM", "ACCEPTED", "Table 1");
        Map<String, Object> before = guestRow(theirs);

        mockMvc.perform(get(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Guest not found"));
        update(theirs, body(perera, "Taken over", "DECLINED", null)).andExpect(status().isNotFound());
        mockMvc.perform(delete(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());

        assertThat(guestRow(theirs)).isEqualTo(before);
    }

    @Test
    void anotherCouplesHouseholdIs404InBodyAndFilter() throws Exception {
        long theirHousehold = insertHousehold(insertCouple(), "Their family");
        long mine = insertGuest(perera, "Nimal Perera", "BRIDE", "PENDING", null);

        create(body(theirHousehold, "Sneaky guest", "PENDING", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Household not found"));
        update(mine, body(theirHousehold, "Nimal Perera", "PENDING", null)).andExpect(status().isNotFound());
        mockMvc.perform(get(URL).param("householdId", String.valueOf(theirHousehold))
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());

        assertThat(guestRow(mine).get("household_id")).isEqualTo(perera);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guest WHERE household_id = ?", Integer.class,
                theirHousehold)).isZero();
    }

    @Test
    void tableRuleIs400AndNothingChanges() throws Exception {
        long id = insertGuest(perera, "Nimal Perera", "BRIDE", "ACCEPTED", "Table 7");
        Map<String, Object> before = guestRow(id);

        create(body(perera, "Kamala Perera", "MAYBE", "Table 2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GUEST_TABLE_NEEDS_ACCEPTED"));
        update(id, body(perera, "Nimal Perera", "DECLINED", "Table 7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GUEST_TABLE_NEEDS_ACCEPTED"));
        assertThat(guestRow(id)).isEqualTo(before);

        // Leaving the table out clears it, so DECLINED is fine
        update(id, body(perera, "Nimal Perera", "DECLINED", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tableLabel").doesNotExist());
    }

    @Test
    void listIsSortedFilteredAndOnlyTheCouplesOwn() throws Exception {
        long abeysekara = insertHousehold(couple, "Abeysekara family");
        long kamala = insertGuest(perera, "Kamala Perera", "BRIDE", "ACCEPTED", null);
        long nimal = insertGuest(perera, "Nimal Perera", "GROOM", "PENDING", null);
        long ruwan = insertGuest(abeysekara, "Ruwan Abeysekara", "GROOM", "ACCEPTED", null);
        insertGuest(insertHousehold(insertCouple(), "Their family"), "Nimal Other", "GROOM", "ACCEPTED", null);

        list().andExpect(jsonPath("$.content[*].id", contains((int) ruwan, (int) kamala, (int) nimal)))
                .andExpect(jsonPath("$.totalElements").value(3));
        list("side", "GROOM").andExpect(jsonPath("$.content[*].id", contains((int) ruwan, (int) nimal)));
        list("rsvpStatus", "ACCEPTED").andExpect(jsonPath("$.content[*].id", contains((int) ruwan, (int) kamala)));
        list("householdId", String.valueOf(perera))
                .andExpect(jsonPath("$.content[*].id", contains((int) kamala, (int) nimal)));
        list("side", "GROOM", "rsvpStatus", "ACCEPTED").andExpect(jsonPath("$.content[*].id", contains((int) ruwan)));
    }

    @Test
    void searchLooksInTheNameOnlyIgnoresCaseAndTreatsWildcardsAsText() throws Exception {
        long nimal = insertGuest(perera, "Nimal Perera", "BRIDE", "PENDING", null);
        jdbc.update("UPDATE guest SET phone = '+94771234567', email = 'nimal_p@example.com' WHERE id = ?", nimal);
        long percent = insertGuest(perera, "100% Kamal", "BRIDE", "PENDING", null);
        insertGuest(perera, "Sunil Silva", "BRIDE", "PENDING", null);

        list("search", "NIMAL").andExpect(jsonPath("$.content[*].id", contains((int) nimal)));
        // Phones and emails saved on guests are hidden now, so they don't match either (SMW-159)
        list("search", "7712345").andExpect(jsonPath("$.totalElements").value(0));
        list("search", "example.com").andExpect(jsonPath("$.totalElements").value(0));
        list("search", "%").andExpect(jsonPath("$.content[*].id", contains((int) percent)));
        // "_" alone would match every name if it weren't escaped
        list("search", "_").andExpect(jsonPath("$.totalElements").value(0));
        list("search", "   ").andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void pagingSplitsTheList() throws Exception {
        for (int i = 1; i <= 5; i++) {
            insertGuest(perera, "Guest " + i, "BRIDE", "PENDING", null);
        }

        list("page", "1", "size", "2")
                .andExpect(jsonPath("$.content[*].fullName", contains("Guest 3", "Guest 4")))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.last").value(false));
    }

    @Test
    void summaryCountsOnlyTheCouplesOwnGuests() throws Exception {
        long silva = insertHousehold(couple, "Silva family");
        insertHousehold(couple, "Empty family");
        insertGuest(perera, "Nimal Perera", "BRIDE", "ACCEPTED", "Table 7");
        insertGuest(perera, "Kamala Perera", "BRIDE", "ACCEPTED", null);
        insertGuest(perera, "Sunil Perera", "BRIDE", "DECLINED", null);
        insertGuest(silva, "Ruwan Silva", "GROOM", "MAYBE", null);
        insertGuest(silva, "Amara Silva", "GROOM", "PENDING", null);
        insertGuest(insertHousehold(insertCouple(), "Their family"), "Not mine", "GROOM", "ACCEPTED", null);

        mockMvc.perform(get(URL + "/summary").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalGuests").value(5))
                .andExpect(jsonPath("$.accepted").value(2))
                .andExpect(jsonPath("$.declined").value(1))
                .andExpect(jsonPath("$.maybe").value(1))
                .andExpect(jsonPath("$.pending").value(1))
                .andExpect(jsonPath("$.peopleComing").value(2))
                .andExpect(jsonPath("$.households").value(3));
    }

    @Test
    void summaryOfAnEmptyListIsAllZero() throws Exception {
        String other = tokenFor(insertCouple());

        mockMvc.perform(get(URL + "/summary").header(HttpHeaders.AUTHORIZATION, other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalGuests").value(0))
                .andExpect(jsonPath("$.accepted").value(0))
                .andExpect(jsonPath("$.pending").value(0))
                .andExpect(jsonPath("$.peopleComing").value(0))
                .andExpect(jsonPath("$.households").value(0));
    }

    private ResultActions list(String... params) throws Exception {
        var request = get(URL).header(HttpHeaders.AUTHORIZATION, token);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mockMvc.perform(put(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String body(long householdId, String name, String status, String table) {
        return "{\"householdId\":" + householdId + ",\"fullName\":\"" + name + "\",\"phone\":null,"
                + "\"side\":\"BRIDE\",\"rsvpStatus\":\"" + status + "\",\"tableLabel\":"
                + (table == null ? "null" : "\"" + table + "\"") + "}";
    }

    private long insertHousehold(Long coupleId, String name) {
        return insert("""
                INSERT INTO household (couple_user_id, name, side, created_at, updated_at)
                VALUES (?, ?, 'BRIDE', now(6), now(6))
                """, coupleId, name);
    }

    private long insertGuest(long householdId, String name, String side, String status, String table) {
        return insert("""
                INSERT INTO guest (household_id, full_name, side, rsvp_status, table_label, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, now(6), now(6))
                """, householdId, name, side, status, table);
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

    private Map<String, Object> guestRow(long id) {
        return jdbc.queryForMap("SELECT * FROM guest WHERE id = ?", id);
    }
}
