package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;

// Real MySQL, real commits: NOT wrapped in a test transaction, because ensureDefaults refuses to
// run inside one and the threads need to see each other's commits. Each test deletes its users,
// which cascades to markers, categories and tasks.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, PlanningSetupService.class, DefaultPlanningCreator.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PlanningSetupServiceTest {

    // The approved mapping (docs/design/task-model.md section 5): title -> budget category name
    private static final Map<String, String> EXPECTED_CATEGORY = Map.ofEntries(
            Map.entry("Book a reception hall", "Venue & reception"),
            Map.entry("Book a photographer", "Photography & video"),
            Map.entry("Book a videographer", "Photography & video"),
            Map.entry("Book a decorator", "Decoration & flowers"),
            Map.entry("Book a florist", "Decoration & flowers"),
            Map.entry("Book a caterer", "Catering & cake"),
            Map.entry("Book bridal dressing", "Bridal dressing & attire"),
            Map.entry("Book groom wear", "Bridal dressing & attire"),
            Map.entry("Order the wedding cake", "Catering & cake"),
            Map.entry("Book music, DJ or a band", "Music & dancing"),
            Map.entry("Book a dancing troupe", "Music & dancing"),
            Map.entry("Book wedding transport", "Transport"),
            Map.entry("Order invitation cards", "Invitations"),
            Map.entry("Book the poruwa ceremony", "Poruwa ceremony & astrology"),
            Map.entry("Choose bridal jewellery", "Jewellery & rings"),
            Map.entry("Consult a wedding astrologer", "Poruwa ceremony & astrology"),
            Map.entry("Prepare the guest list", "-"),
            Map.entry("Choose the wedding outfits", "Bridal dressing & attire"),
            Map.entry("Buy the rings", "Jewellery & rings"),
            Map.entry("Send invitations", "Invitations"),
            Map.entry("Plan the table seating", "-"),
            Map.entry("Register the marriage", "Other"),
            Map.entry("Plan the honeymoon", "Honeymoon"),
            Map.entry("Plan the homecoming", "Homecoming"),
            Map.entry("Order wedding cake boxes for guests", "Catering & cake"));

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private PlanningSetupService planningSetupService;

    @Autowired
    private DefaultPlanningCreator defaultPlanningCreator;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private JdbcTemplate jdbc;
    private final List<Long> createdUsers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void deleteTestUsers() {
        // Cascades to the marker, categories and tasks
        createdUsers.forEach(id -> jdbc.update("delete from users where id = ?", id));
        createdUsers.clear();
    }

    @Test
    void firstCallCreatesTheApprovedDefaults() {
        Long coupleId = insertCouple();

        planningSetupService.ensureDefaults(coupleId);

        assertThat(count("couple_planning_setup", coupleId)).isEqualTo(1);
        assertThat(jdbc.queryForList("""
                select name from budget_category where couple_user_id = ?
                order by display_order, id
                """, String.class, coupleId)).containsExactly(
                "Venue & reception", "Poruwa ceremony & astrology", "Photography & video",
                "Catering & cake", "Bridal dressing & attire", "Decoration & flowers", "Music & dancing",
                "Invitations", "Transport", "Jewellery & rings", "Homecoming", "Honeymoon", "Other");
        assertThat(jdbc.queryForObject(
                "select count(*) from budget_category where couple_user_id = ? and planned_amount <> 0",
                Integer.class, coupleId)).isZero();

        // Each task's category is one of THIS couple's categories, matched by name
        List<Map<String, Object>> tasks = jdbc.queryForList("""
                select t.title, t.display_order, t.status, t.is_default, coalesce(c.name, '-') as category,
                       c.couple_user_id as category_owner
                from task t left join budget_category c on c.id = t.budget_category_id
                where t.couple_user_id = ?
                order by t.display_order, t.id
                """, coupleId);
        assertThat(tasks).hasSize(25);
        for (int i = 0; i < tasks.size(); i++) {
            Map<String, Object> task = tasks.get(i);
            String title = (String) task.get("title");
            assertThat(task.get("display_order")).isEqualTo(i + 1);
            assertThat(task.get("status")).isEqualTo("NO_VENDOR");
            assertThat(task.get("is_default")).isEqualTo(true);
            assertThat(task.get("category")).as(title).isEqualTo(EXPECTED_CATEGORY.get(title));
            if (!"-".equals(task.get("category"))) {
                assertThat(((Number) task.get("category_owner")).longValue()).isEqualTo(coupleId);
            }
        }
        // Vendor tasks keep their vendor category
        assertThat(jdbc.queryForObject("""
                select count(*) from task where couple_user_id = ? and vendor_category_id is not null
                """, Integer.class, coupleId)).isEqualTo(16);
    }

    @Test
    void secondCallCreatesNothingNew() {
        Long coupleId = insertCouple();
        planningSetupService.ensureDefaults(coupleId);
        List<Long> taskIds = ids("task", coupleId);
        List<Long> categoryIds = ids("budget_category", coupleId);

        planningSetupService.ensureDefaults(coupleId);

        assertThat(count("couple_planning_setup", coupleId)).isEqualTo(1);
        assertThat(ids("task", coupleId)).isEqualTo(taskIds);
        assertThat(ids("budget_category", coupleId)).isEqualTo(categoryIds);
    }

    @Test
    void twoRequestsAtOnceCreateOnlyOneSet() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // A few rounds, since one round may not really overlap
            for (int round = 0; round < 5; round++) {
                Long coupleId = insertCouple();
                CountDownLatch start = new CountDownLatch(1);
                Future<?> first = pool.submit(() -> awaitThenEnsure(start, coupleId));
                Future<?> second = pool.submit(() -> awaitThenEnsure(start, coupleId));
                start.countDown();

                // get() rethrows anything a thread threw
                first.get(60, TimeUnit.SECONDS);
                second.get(60, TimeUnit.SECONDS);

                assertThat(count("couple_planning_setup", coupleId)).as("round %d", round).isEqualTo(1);
                assertThat(count("budget_category", coupleId)).as("round %d", round).isEqualTo(13);
                assertThat(count("task", coupleId)).as("round %d", round).isEqualTo(25);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void duplicateMarkerFailsInsideTheCreatorAndSavesNothing() {
        Long coupleId = insertCouple();
        planningSetupService.ensureDefaults(coupleId);

        // What the losing request sees: the marker insert fails, its transaction rolls back
        assertThatThrownBy(() -> defaultPlanningCreator.create(coupleId))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(count("couple_planning_setup", coupleId)).isEqualTo(1);
        assertThat(count("budget_category", coupleId)).isEqualTo(13);
        assertThat(count("task", coupleId)).isEqualTo(25);
    }

    @Test
    void aFailureHalfwayRollsBackTheMarkerToo() {
        Long coupleId = insertCouple();
        // Can't happen via the API (endpoints create defaults first), but proves it's one transaction
        jdbc.update("""
                insert into budget_category (couple_user_id, name, created_at, updated_at)
                values (?, 'Transport', now(6), now(6))
                """, coupleId);

        assertThatThrownBy(() -> planningSetupService.ensureDefaults(coupleId))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(count("couple_planning_setup", coupleId)).isZero();
        assertThat(count("budget_category", coupleId)).isEqualTo(1);
        assertThat(count("task", coupleId)).isZero();
    }

    @Test
    void deletedDefaultsDontComeBack() {
        Long coupleId = insertCouple();
        planningSetupService.ensureDefaults(coupleId);
        jdbc.update("delete from task where couple_user_id = ?", coupleId);
        jdbc.update("delete from budget_category where couple_user_id = ?", coupleId);

        planningSetupService.ensureDefaults(coupleId);

        assertThat(count("task", coupleId)).isZero();
        assertThat(count("budget_category", coupleId)).isZero();
        assertThat(count("couple_planning_setup", coupleId)).isEqualTo(1);
    }

    @Test
    void twoCouplesEachGetTheirOwnSet() {
        Long first = insertCouple();
        Long second = insertCouple();

        planningSetupService.ensureDefaults(first);
        planningSetupService.ensureDefaults(second);

        assertThat(count("budget_category", first)).isEqualTo(13);
        assertThat(count("budget_category", second)).isEqualTo(13);
        assertThat(count("task", first)).isEqualTo(25);
        assertThat(count("task", second)).isEqualTo(25);
        // No task points at the other couple's categories
        assertThat(jdbc.queryForObject("""
                select count(*) from task t join budget_category c on c.id = t.budget_category_id
                where t.couple_user_id in (?, ?) and c.couple_user_id <> t.couple_user_id
                """, Integer.class, first, second)).isZero();
    }

    @Test
    void refusesToRunInsideATransaction() {
        Long coupleId = insertCouple();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> planningSetupService.ensureDefaults(coupleId)))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(count("couple_planning_setup", coupleId)).isZero();
    }

    private void awaitThenEnsure(CountDownLatch start, Long coupleId) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        planningSetupService.ensureDefaults(coupleId);
    }

    // Plain SQL so this test doesn't depend on the user module.
    private Long insertCouple() {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> connection.prepareStatement("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test User', now(6), now(6))
                """, new String[] { "id" }), key);
        Long id = key.getKey().longValue();
        createdUsers.add(id);
        return id;
    }

    private int count(String table, Long coupleId) {
        return jdbc.queryForObject("select count(*) from " + table + " where couple_user_id = ?",
                Integer.class, coupleId);
    }

    private List<Long> ids(String table, Long coupleId) {
        return jdbc.queryForList("select id from " + table + " where couple_user_id = ? order by id",
                Long.class, coupleId);
    }
}
