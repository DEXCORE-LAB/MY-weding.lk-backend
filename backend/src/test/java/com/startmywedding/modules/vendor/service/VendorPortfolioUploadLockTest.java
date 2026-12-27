package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.vendor.dto.response.PortfolioPhotoResponse;

// LP: two uploads at the same moment for a vendor with 11 photos. Both pass the quick check and store a file
// (the barrier makes sure), then the vendor row lock lets only one save; the other sees 12, gets the limit and
// its file is deleted. No test transaction: every call really commits.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(ValidationAutoConfiguration.class)
@Import({ JpaConfig.class, VendorPortfolioService.class, VendorPortfolioWriter.class, PortfolioFileCleaner.class,
        VendorPortfolioUploadLockTest.Beans.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VendorPortfolioUploadLockTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Beans {
        @Bean
        RecordingStorage recordingStorage() {
            return new RecordingStorage();
        }
    }

    // Both uploads wait for each other here, so both are past the quick check before either saves
    static class RecordingStorage implements FileStorageService {
        final CyclicBarrier bothUploading = new CyclicBarrier(2);
        final Set<String> stored = ConcurrentHashMap.newKeySet();
        final Set<String> deleted = ConcurrentHashMap.newKeySet();

        @Override
        public String upload(MultipartFile file, String folder) {
            try {
                bothUploading.await(30, TimeUnit.SECONDS);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            String key = folder + "/" + UUID.randomUUID() + ".jpg";
            stored.add(key);
            return key;
        }

        @Override
        public void delete(String key) {
            deleted.add(key);
        }

        @Override
        public String getUrl(String key) {
            return "http://files/" + key;
        }
    }

    @Autowired
    private VendorPortfolioService service;

    @Autowired
    private RecordingStorage storage;

    @Autowired
    private JdbcTemplate jdbc;

    private Long userId;
    private Long vendorId;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @BeforeEach
    void setUp() {
        userId = insert("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@lock-test.local'), 'hash', 'VENDOR', 'Lock Test', now(6), now(6))
                """);
        vendorId = insert("""
                insert into vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                select %d, id, 'Lock Test Vendor', 'COLOMBO', 'APPROVED', now(6), now(6)
                from vendor_category where code = 'PHOTOGRAPHER'
                """.formatted(userId));
        for (int i = 0; i < 11; i++) {
            jdbc.update("""
                    insert into vendor_portfolio_photo (vendor_id, storage_key, created_at, updated_at)
                    values (?, ?, now(6), now(6))
                    """, vendorId, "portfolio/existing-" + vendorId + "-" + i + ".jpg");
        }
    }

    @AfterEach
    void cleanUp() {
        pool.shutdownNow();
        jdbc.update("delete from vendor_portfolio_photo where vendor_id = ?", vendorId);
        jdbc.update("delete from vendor where id = ?", vendorId);
        jdbc.update("delete from users where id = ?", userId);
    }

    @Test
    void twoUploadsAtOnceWithElevenPhotosSaveOnlyOne() throws Exception {
        Future<PortfolioPhotoResponse> first = pool.submit(() -> service.upload(userId, file(), "First"));
        Future<PortfolioPhotoResponse> second = pool.submit(() -> service.upload(userId, file(), "Second"));

        List<Object> results = List.of(outcome(first), outcome(second));

        assertThat(results).filteredOn(PortfolioPhotoResponse.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(BadRequestException.class::isInstance).singleElement()
                .satisfies(ex -> assertThat(((BadRequestException) ex).getCode())
                        .isEqualTo(PortfolioErrorCodes.PORTFOLIO_LIMIT_REACHED));

        Integer photos = jdbc.queryForObject("select count(*) from vendor_portfolio_photo where vendor_id = ?",
                Integer.class, vendorId);
        assertThat(photos).isEqualTo(12);

        // Both files were stored; only the one without a row was deleted
        String savedKey = jdbc.queryForObject("""
                select storage_key from vendor_portfolio_photo where vendor_id = ? and storage_key not like ?
                """, String.class, vendorId, "portfolio/existing-%");
        assertThat(storage.stored).hasSize(2).contains(savedKey);
        assertThat(storage.deleted).hasSize(1).doesNotContain(savedKey);
        assertThat(storage.stored).containsAll(storage.deleted);
    }

    private static Object outcome(Future<PortfolioPhotoResponse> future) throws Exception {
        try {
            return future.get(60, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            return ex.getCause();
        }
    }

    private static MockMultipartFile file() {
        return new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8 });
    }

    private Long insert(String sql) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }
}
