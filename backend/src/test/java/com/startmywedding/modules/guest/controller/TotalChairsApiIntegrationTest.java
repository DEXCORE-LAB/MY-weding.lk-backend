package com.startmywedding.modules.guest.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import com.startmywedding.modules.guest.service.GuestService;
import com.startmywedding.modules.guest.service.GuestSettingsService;
import com.startmywedding.modules.guest.service.GuestSummaryService;

/**
 * SMW-159, chairs in the hall, on a real MySQL with the real security and services.
 * Every call commits; the created couples are deleted afterwards (their rows cascade).
 */
@WebMvcTest(GuestController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        GuestService.class, GuestSummaryService.class, GuestSettingsService.class })
@TestPropertySource(properties = "jwt.secret=" + HouseholdControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class TotalChairsApiIntegrationTest {

    private static final String URL = "/api/v1/couple/guests/chairs";
    private static final String SUMMARY = "/api/v1/couple/guests/summary";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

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
    void withoutARowTheSummaryWorksAndTheChairsAreNull() throws Exception {
        assertThat(rows(couple)).isZero();
        assertSummary(couple, null);
        assertThat(rows(couple)).isZero();
    }

    @Test
    void saveChangeAndRemove() throws Exception {
        save(couple, "100").andExpect(status().isOk()).andExpect(jsonPath("$.totalChairs").value(100));
        assertSummary(couple, 100);

        save(couple, "120").andExpect(status().isOk());
        assertSummary(couple, 120);

        save(couple, "null").andExpect(status().isOk());
        assertSummary(couple, null);
        assertThat(rows(couple)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = { "1", "5000" })
    void theLimitsThemselvesAreFine(String chairs) throws Exception {
        save(couple, chairs).andExpect(status().isOk());
        assertSummary(couple, Integer.valueOf(chairs));
    }

    // Text also means "100" and "": Jackson would read them as 100 and as "remove it"
    @ParameterizedTest
    @ValueSource(strings = { "100.5", "100.0", "0", "-1", "5001", "99999999999", "\"abc\"", "\"100\"", "\"\"",
            "true", "[100]", "{}" })
    void anythingElseIs400AndTheSavedNumberStays(String chairs) throws Exception {
        save(couple, "80").andExpect(status().isOk());

        save(couple, chairs).andExpect(status().isBadRequest());

        assertSummary(couple, 80);
    }

    @Test
    void aCoupleOnlySeesAndChangesTheirOwnNumber() throws Exception {
        Long other = insertCouple();
        save(couple, "100").andExpect(status().isOk());
        assertSummary(other, null);

        save(other, "50").andExpect(status().isOk());
        assertSummary(couple, 100);

        save(other, "null").andExpect(status().isOk());
        assertSummary(couple, 100);
        assertSummary(other, null);
    }

    @Test
    void savesAtTheSameMomentForANewCoupleAllWorkAndMakeOneRow() throws Exception {
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            // Many new couples, since one try could miss the race
            for (int round = 0; round < 25; round++) {
                Long newCouple = insertCouple();
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Integer>> statuses = new ArrayList<>();
                for (int i = 1; i <= threads; i++) {
                    String chairs = String.valueOf(i * 10);
                    statuses.add(pool.submit(() -> {
                        start.await();
                        return save(newCouple, chairs).andReturn().getResponse().getStatus();
                    }));
                }
                start.countDown();
                for (Future<Integer> status : statuses) {
                    assertThat(status.get(30, TimeUnit.SECONDS)).isEqualTo(200);
                }
                assertThat(rows(newCouple)).isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT total_chairs FROM guest_settings WHERE couple_user_id = ?",
                        Integer.class, newCouple)).isIn(10, 20, 30, 40);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void onlyACoupleMaySaveThem() throws Exception {
        String body = "{\"totalChairs\":100}";
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        for (Role role : List.of(Role.VENDOR, Role.ADMIN)) {
            mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                            .header(HttpHeaders.AUTHORIZATION,
                                    "Bearer " + jwtService.generateAccessToken(couple, "user@example.com", role)))
                    .andExpect(status().isForbidden());
        }
        assertThat(rows(couple)).isZero();
    }

    private ResultActions save(Long coupleId, String chairs) throws Exception {
        return mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, tokenFor(coupleId))
                .contentType(MediaType.APPLICATION_JSON).content("{\"totalChairs\":" + chairs + "}"));
    }

    private void assertSummary(Long coupleId, Integer chairs) throws Exception {
        ResultActions summary = mockMvc.perform(get(SUMMARY).header(HttpHeaders.AUTHORIZATION, tokenFor(coupleId)))
                .andExpect(status().isOk());
        if (chairs == null) {
            summary.andExpect(content().string(org.hamcrest.Matchers.containsString("\"totalChairs\":null")));
        } else {
            summary.andExpect(jsonPath("$.totalChairs").value(chairs));
        }
    }

    private int rows(Long coupleId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM guest_settings WHERE couple_user_id = ?", Integer.class,
                coupleId);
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
