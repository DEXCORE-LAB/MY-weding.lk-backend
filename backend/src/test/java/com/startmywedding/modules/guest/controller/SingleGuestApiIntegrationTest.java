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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.guest.service.GuestService;
import com.startmywedding.modules.guest.service.GuestSettingsService;
import com.startmywedding.modules.guest.service.GuestSummaryService;
import com.startmywedding.modules.guest.service.HouseholdService;
import com.startmywedding.modules.guest.service.SingleGuestService;
import com.startmywedding.modules.invitation.controller.CoupleRsvpController;
import com.startmywedding.modules.invitation.controller.InvitationController;
import com.startmywedding.modules.invitation.controller.RsvpController;
import com.startmywedding.modules.invitation.service.CoupleRsvpService;
import com.startmywedding.modules.invitation.service.InvitationService;
import com.startmywedding.modules.invitation.service.RsvpService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;

/**
 * SMW-159 on a real MySQL with the real security and services: friends and others, from adding to replying.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest({ SingleGuestController.class, HouseholdController.class, GuestController.class,
        InvitationController.class, RsvpController.class, CoupleRsvpController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        SingleGuestService.class, HouseholdService.class, GuestService.class, GuestSummaryService.class, GuestSettingsService.class,
        GuestDirectory.class, InvitationService.class, RsvpService.class, CoupleRsvpService.class,
        UserService.class, WeddingDetailsService.class })
@TestPropertySource(properties = {
        "jwt.secret=" + HouseholdControllerTest.TEST_SECRET,
        "app.frontend-url=http://localhost:5173" })
@Testcontainers(disabledWithoutDocker = true)
class SingleGuestApiIntegrationTest {

    private static final String URL = "/api/v1/couple/single-guests";
    private static final String HOUSEHOLDS = "/api/v1/couple/households";
    private static final String GUESTS = "/api/v1/couple/guests";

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
    void createSavesTheHouseholdAndItsOnePerson() throws Exception {
        JsonNode friend = add("FRIEND", "  Kasun Silva ");

        Map<String, Object> household = householdRow(friend.get("householdId").asLong());
        assertThat(household).containsEntry("couple_user_id", couple).containsEntry("name", "Kasun Silva")
                .containsEntry("type", "FRIEND").containsEntry("contact_phone", "+94771234567")
                .containsEntry("contact_email", "kasun@example.com");
        Map<String, Object> guest = guestOf(friend.get("householdId").asLong());
        assertThat(guest).containsEntry("full_name", "Kasun Silva").containsEntry("side", "GROOM")
                .containsEntry("phone", null).containsEntry("email", null);
        assertThat(guest.get("id")).isEqualTo(friend.get("guestId").asLong());
    }

    @Test
    void aFriendCanBecomeOtherAndBackAndBothNamesChange() throws Exception {
        long id = add("FRIEND", "Kasun Silva").get("householdId").asLong();

        call(put(URL + "/" + id), body("OTHER", "Kasun De Silva").replace("PENDING", "ACCEPTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("OTHER"))
                .andExpect(jsonPath("$.rsvpUpdatedBy").value("COUPLE"));
        assertThat(householdRow(id)).containsEntry("name", "Kasun De Silva").containsEntry("type", "OTHER");
        assertThat(guestOf(id)).containsEntry("full_name", "Kasun De Silva").containsEntry("rsvp_status", "ACCEPTED");

        call(put(URL + "/" + id), body("FRIEND", "Kasun Silva")).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("FRIEND"));
    }

    @Test
    void aRealHouseholdAndAnotherCouplesFriendAre404AndStayUnchanged() throws Exception {
        long family = insertHousehold(couple, "Perera family", "HOUSEHOLD");
        long theirs = insertHousehold(insertCouple(), "Their friend", "FRIEND");

        for (long id : List.of(family, theirs, 999999999L)) {
            call(put(URL + "/" + id), body("FRIEND", "Taken over")).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Guest not found"));
        }
        assertThat(householdRow(family)).containsEntry("name", "Perera family").containsEntry("type", "HOUSEHOLD");
        assertThat(householdRow(theirs)).containsEntry("name", "Their friend");
    }

    @Test
    void theOtherEndpointsKeepItOnePerson() throws Exception {
        long family = insertHousehold(couple, "Perera family", "HOUSEHOLD");
        JsonNode friend = add("FRIEND", "Kasun Silva");
        long id = friend.get("householdId").asLong();
        String guestUrl = GUESTS + "/" + friend.get("guestId").asLong();
        String intoFriend = "{\"householdId\":" + id + ",\"fullName\":\"Second\",\"side\":\"GROOM\",\"rsvpStatus\":\"PENDING\"}";

        for (ResultActions refused : List.of(
                call(post(GUESTS), intoFriend),
                call(put(guestUrl), intoFriend.replace("\"householdId\":" + id, "\"householdId\":" + family)),
                call(delete(guestUrl), ""),
                call(put(HOUSEHOLDS + "/" + id), "{\"name\":\"Silva family\",\"side\":\"GROOM\"}"))) {
            refused.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SINGLE_GUEST_ONLY"));
        }
        assertThat(guestOf(id)).containsEntry("full_name", "Kasun Silva");
        assertThat(householdRow(id)).containsEntry("name", "Kasun Silva");
    }

    @Test
    void deletingTheHouseholdDeletesThePersonAndTheInvitation() throws Exception {
        long id = add("FRIEND", "Kasun Silva").get("householdId").asLong();
        call(post(HOUSEHOLDS + "/" + id + "/rsvp-link"), "").andExpect(status().isOk());

        call(delete(HOUSEHOLDS + "/" + id), "").andExpect(status().isNoContent());

        assertThat(count("household", "id", id)).isZero();
        assertThat(count("guest", "household_id", id)).isZero();
        assertThat(count("invitation", "household_id", id)).isZero();
    }

    @Test
    void aFriendRepliesThroughTheirOwnLinkLikeAHousehold() throws Exception {
        JsonNode friend = add("FRIEND", "Kasun Silva");
        String link = json.readTree(call(post(HOUSEHOLDS + "/" + friend.get("householdId").asLong() + "/rsvp-link"), "")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("url").asText();
        String rsvp = "/api/v1/rsvp/" + link.substring(link.lastIndexOf('/') + 1);

        // No login: the link is enough
        mockMvc.perform(put(rsvp).contentType(MediaType.APPLICATION_JSON).content(
                        "{\"answers\":[{\"guestId\":" + friend.get("guestId").asLong() + ",\"rsvpStatus\":\"ACCEPTED\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdName").value("Kasun Silva"));

        call(get("/api/v1/couple/rsvps"), "")
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("FRIEND"))
                .andExpect(jsonPath("$[0].guests[0].rsvpStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].guests[0].rsvpUpdatedBy").value("GUEST"));
    }

    @Test
    void listsShowTheTypeAndTheSummaryCountsEachOnItsOwn() throws Exception {
        insertHousehold(couple, "Perera family", "HOUSEHOLD");
        add("FRIEND", "Amal Friend");
        add("FRIEND", "Bimal Friend");
        add("OTHER", "Chamara Other");
        insertHousehold(insertCouple(), "Not mine", "FRIEND");

        call(get(HOUSEHOLDS), "").andExpect(jsonPath("$[*].type", contains("FRIEND", "FRIEND", "OTHER", "HOUSEHOLD")))
                .andExpect(jsonPath("$[*].guestCount", contains(1, 1, 1, 0)));
        call(get(GUESTS), "")
                .andExpect(jsonPath("$.content[*].householdType", contains("FRIEND", "FRIEND", "OTHER")));
        call(get(GUESTS + "/summary"), "")
                .andExpect(jsonPath("$.totalGuests").value(3))
                .andExpect(jsonPath("$.households").value(1))
                .andExpect(jsonPath("$.friends").value(2))
                .andExpect(jsonPath("$.others").value(1));
    }

    @Test
    void householdsSavedBeforeThisTicketAreRealHouseholds() {
        jdbc.update("INSERT INTO household (couple_user_id, name, side, created_at, updated_at) "
                + "VALUES (?, 'Old family', 'BRIDE', now(6), now(6))", couple);

        assertThat(jdbc.queryForObject("SELECT type FROM household WHERE couple_user_id = ?", String.class, couple))
                .isEqualTo("HOUSEHOLD");
    }

    private JsonNode add(String type, String name) throws Exception {
        return json.readTree(call(post(URL), body(type, name)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String body(String type, String name) {
        return "{\"type\":\"" + type + "\",\"fullName\":\"" + name + "\",\"side\":\"GROOM\",\"rsvpStatus\":\"PENDING\","
                + "\"phone\":\"+94771234567\",\"email\":\"kasun@example.com\"}";
    }

    private Map<String, Object> householdRow(long id) {
        return jdbc.queryForMap("SELECT * FROM household WHERE id = ?", id);
    }

    // Fails when there isn't exactly one
    private Map<String, Object> guestOf(long householdId) {
        return jdbc.queryForMap("SELECT * FROM guest WHERE household_id = ?", householdId);
    }

    private int count(String table, String column, long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, id);
    }

    private long insertHousehold(Long coupleId, String name, String type) {
        return insert("""
                INSERT INTO household (couple_user_id, name, type, side, created_at, updated_at)
                VALUES (?, ?, ?, 'BRIDE', now(6), now(6))
                """, coupleId, name, type);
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
}
