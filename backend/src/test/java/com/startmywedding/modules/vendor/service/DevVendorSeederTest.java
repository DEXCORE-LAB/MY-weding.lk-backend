package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.dto.request.VendorFieldRules;
import com.startmywedding.modules.vendor.dto.response.CategoryAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.CategoryResponse;
import com.startmywedding.modules.vendor.dto.response.PackageAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.PackageResponse;
import com.startmywedding.modules.vendor.dto.response.VendorDetailResponse;
import com.startmywedding.modules.vendor.dto.response.VendorSummaryResponse;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.persistence.EntityManager;

// Runs the demo seeder against a throwaway MySQL (skipped if Docker isn't running).
// The seeder is built by hand with a chosen password, so @Profile("dev") isn't needed here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, UserService.class, VendorAccountService.class, VendorQueryService.class, DevVendorSeederTest.FastPasswords.class })
@Testcontainers(disabledWithoutDocker = true)
class DevVendorSeederTest {

    private static final String PASSWORD = "DemoPass123";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    // Low BCrypt cost so 27 users don't slow the test down
    @TestConfiguration
    static class FastPasswords {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private UserService userService;

    @Autowired
    private VendorAccountService vendorAccountService;

    @Autowired
    private VendorQueryService queryService;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private CategoryAttributeRepository attributeRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorPackageRepository packageRepository;

    @Autowired
    private PackageAttributeValueRepository valueRepository;

    @Test
    void onlyRunsInTheDevProfile() {
        assertThat(DevVendorSeeder.class.getAnnotation(Profile.class).value()).containsExactly("dev");
    }

    @Test
    void runningTwiceCreatesTheDataOnce() {
        DevVendorSeeder seeder = seeder(PASSWORD);

        seeder.run(null);
        clear();
        long vendors = vendorRepository.count();
        long packages = packageRepository.count();
        seeder.run(null);
        clear();

        assertThat(vendors).isEqualTo(26);
        assertThat(vendorRepository.count()).isEqualTo(vendors);
        assertThat(packageRepository.count()).isEqualTo(packages);
    }

    @Test
    void usersAreCreatedThroughUserServiceWithTheRightRoles() {
        seeder(PASSWORD).run(null);
        clear();

        assertThat(userService.findAccountByEmail("demo.vendor01@example.com")).get()
                .satisfies(a -> assertThat(a.role()).isEqualTo(Role.VENDOR));
        assertThat(userService.existsByEmail("demo.vendor26@example.com")).isTrue();
        assertThat(userService.existsByEmail("demo.vendor27@example.com")).isFalse();
        assertThat(userService.findAccountByEmail("demo.couple01@example.com")).get()
                .satisfies(a -> assertThat(a.role()).isEqualTo(Role.COUPLE));

        Vendor first = vendorRepository.findByUserId(userService.findAccountByEmail("demo.vendor01@example.com")
                .orElseThrow().id()).orElseThrow();
        assertThat(first.getBusinessName()).isEqualTo("Demo Lotus Reception Hall");
        assertThat(first.getEmail()).isEqualTo("demo.vendor01@example.com");
    }

    @Test
    void demoAccountsAreEmailVerified() {
        seeder(PASSWORD).run(null);
        clear();

        assertThat(verified("demo.couple01@example.com")).isTrue();
        assertThat(verified("demo.vendor01@example.com")).isTrue();
        assertThat(verified("demo.vendor26@example.com")).isTrue();
    }

    @Test
    void demoVendorAccountStatusesMatchTheirVendorRows() {
        seeder(PASSWORD).run(null);
        clear();

        // 01-24 approved, 25-26 pending (SMW-90)
        assertThat(vendorStatus("demo.vendor01@example.com")).contains(VendorAccountStatus.APPROVED);
        assertThat(vendorStatus("demo.vendor24@example.com")).contains(VendorAccountStatus.APPROVED);
        assertThat(vendorStatus("demo.vendor25@example.com")).contains(VendorAccountStatus.PENDING_REVIEW);
        assertThat(vendorStatus("demo.vendor26@example.com")).contains(VendorAccountStatus.PENDING_REVIEW);
        assertThat(vendorStatus("demo.couple01@example.com")).isEmpty();
    }

    @Test
    void everyDemoVendorHasAValidTestPhone() {
        seeder(PASSWORD).run(null);
        clear();

        assertThat(vendorRepository.findAll()).hasSize(26)
                .allSatisfy(v -> assertThat(v.getPhone()).matches(VendorFieldRules.PHONE_REGEX));
        assertThat(phoneOf("demo.vendor01@example.com")).isEqualTo("+94770000001");
        assertThat(phoneOf("demo.vendor26@example.com")).isEqualTo("+94770000026");
    }

    @Test
    void demoVendorsSeededBeforeSmw121GetAPhoneOnTheNextRun() {
        seeder(PASSWORD).run(null);
        // Like an old dev database: no phones, except one a developer set by hand
        entityManager.createNativeQuery("UPDATE vendor SET phone = NULL").executeUpdate();
        entityManager.createNativeQuery("""
                UPDATE vendor v JOIN users u ON u.id = v.user_id SET v.phone = '+94711111111'
                WHERE u.email = 'demo.vendor02@example.com'
                """).executeUpdate();
        clear();

        seeder(PASSWORD).run(null);
        clear();

        assertThat(phoneOf("demo.vendor01@example.com")).isEqualTo("+94770000001");
        assertThat(phoneOf("demo.vendor02@example.com")).isEqualTo("+94711111111");
        assertThat(phoneOf("demo.vendor26@example.com")).isEqualTo("+94770000026");
    }

    @Test
    void demoAccountsSeededBeforeSmw51GetVerifiedOnTheNextRun() {
        seeder(PASSWORD).run(null);
        // Like an old dev database: the accounts exist but were never verified
        entityManager.createNativeQuery("UPDATE users SET email_verified = FALSE").executeUpdate();
        clear();

        seeder(PASSWORD).run(null);
        clear();

        assertThat(verified("demo.couple01@example.com")).isTrue();
        assertThat(verified("demo.vendor26@example.com")).isTrue();
    }

    @Test
    void newDemoCoupleHasBothNames() {
        seeder(PASSWORD).run(null);
        clear();

        assertThat(coupleNames()).isEqualTo(new CoupleNames("Demo Bride", "Demo Groom"));
    }

    @Test
    void demoCoupleSeededBeforeSmw156GetsNamesOnTheNextRun() {
        seeder(PASSWORD).run(null);
        // Like an old dev database: the couple exists without names
        setCoupleNames(null, null);

        seeder(PASSWORD).run(null);
        clear();

        assertThat(coupleNames()).isEqualTo(new CoupleNames("Demo Bride", "Demo Groom"));
    }

    @Test
    void demoCoupleNamesSetByHandStay() {
        seeder(PASSWORD).run(null);
        setCoupleNames("Nimali", "Kasun");

        seeder(PASSWORD).run(null);
        clear();
        assertThat(coupleNames()).isEqualTo(new CoupleNames("Nimali", "Kasun"));

        // Only the empty one is filled
        setCoupleNames("Nimali", null);
        seeder(PASSWORD).run(null);
        clear();
        assertThat(coupleNames()).isEqualTo(new CoupleNames("Nimali", "Demo Groom"));
    }

    @Test
    void nextRunDoesNotTouchACoupleThatHasNames() {
        seeder(PASSWORD).run(null);
        clear();
        // Any save would move this date to now
        entityManager.createNativeQuery("UPDATE users SET updated_at = '2026-01-01 00:00:00'").executeUpdate();
        clear();

        seeder(PASSWORD).run(null);
        clear();

        Number untouched = (Number) entityManager.createNativeQuery("""
                SELECT COUNT(*) FROM users
                WHERE email = 'demo.couple01@example.com' AND updated_at = '2026-01-01 00:00:00'
                """).getSingleResult();
        assertThat(untouched.intValue()).isEqualTo(1);
    }

    @Test
    void publicApiShowsTwentyFourApprovedDemoVendors() {
        seeder(PASSWORD).run(null);
        clear();

        PageResponse<VendorSummaryResponse> all = queryService.listVendors(null, null, null, null, 0, 50);

        assertThat(all.totalElements()).isEqualTo(24);
        assertThat(all.content()).allSatisfy(v -> {
            assertThat(v.businessName()).startsWith("Demo ");
            assertThat(v.startingPrice()).isNotNull();
            assertThat(v.businessName()).doesNotContain("Pending");
        });
        // Every category has at least one approved vendor
        assertThat(all.content().stream().map(v -> v.category().code()).collect(Collectors.toSet()))
                .hasSize(16);
        assertThat(all.content().stream().map(VendorSummaryResponse::district).collect(Collectors.toSet()))
                .hasSizeGreaterThanOrEqualTo(10);
        assertThat(vendorRepository.findAll()).filteredOn(v -> v.getLatitude() != null).hasSizeGreaterThanOrEqualTo(10);
    }

    @Test
    void pendingDemoVendorsAreHidden() {
        seeder(PASSWORD).run(null);
        clear();

        List<Vendor> pending = vendorRepository.findAll().stream()
                .filter(v -> v.getStatus() == VendorStatus.PENDING)
                .toList();

        assertThat(pending).hasSize(2);
        for (Vendor vendor : pending) {
            assertThatThrownBy(() -> queryService.getVendor(vendor.getId()))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Test
    void draftPrivateAndDeletedPackagesExistButStayHidden() {
        seeder(PASSWORD).run(null);
        clear();

        VendorSummaryResponse studio = queryService.listVendors("PHOTOGRAPHER", District.COLOMBO, null, null, 0, 12)
                .content().get(0);
        assertThat(studio.businessName()).isEqualTo("Demo Moonlight Studio");
        assertThat(studio.startingPrice()).isEqualByComparingTo("85000");

        // 2 public published + draft + private + soft-deleted, counted straight from the table
        Number rows = (Number) entityManager
                .createNativeQuery("select count(*) from vendor_package where vendor_id = ?1")
                .setParameter(1, studio.id())
                .getSingleResult();
        assertThat(rows.intValue()).isEqualTo(5);

        VendorDetailResponse detail = queryService.getVendor(studio.id());
        assertThat(detail.packages()).extracting(PackageResponse::name)
                .containsExactly("Essential Coverage", "Premium Coverage");
    }

    @Test
    void everyPublicPackageHasValidAdvanceAndItsRequiredFields() {
        seeder(PASSWORD).run(null);
        clear();

        Map<String, Set<String>> requiredByCategory = queryService.listCategories().stream()
                .collect(Collectors.toMap(CategoryResponse::code, c -> c.attributes().stream()
                        .filter(CategoryAttributeResponse::required)
                        .map(CategoryAttributeResponse::key)
                        .collect(Collectors.toSet())));

        for (VendorSummaryResponse summary : queryService.listVendors(null, null, null, null, 0, 50).content()) {
            VendorDetailResponse detail = queryService.getVendor(summary.id());
            assertThat(detail.packages()).as(detail.businessName()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
            for (PackageResponse pkg : detail.packages()) {
                assertThat(pkg.advancePercent()).as(pkg.name()).isBetween(10, 20);
                assertThat(pkg.price()).as(pkg.name()).isGreaterThan(BigDecimal.ZERO);
                assertThat(pkg.attributes()).extracting(PackageAttributeResponse::key).as(pkg.name())
                        .containsAll(requiredByCategory.get(detail.category().code()));
            }
        }
    }

    @Test
    void fourVendorsHaveTheFreeMaximumOfThreePackages() {
        seeder(PASSWORD).run(null);
        clear();

        List<VendorDetailResponse> withThree = queryService.listVendors(null, null, null, null, 0, 50).content()
                .stream()
                .map(v -> queryService.getVendor(v.id()))
                .filter(d -> d.packages().size() == 3)
                .toList();

        assertThat(withThree).extracting(VendorDetailResponse::businessName).containsExactlyInAnyOrder(
                "Demo Lotus Reception Hall", "Demo Storyline Films", "Demo Spice Garden Caterers", "Demo Rhythm Band");
        assertThat(withThree.stream().map(d -> d.category().code()).collect(Collectors.toSet())).hasSize(4);
        assertThat(withThree).anySatisfy(d -> assertThat(d.latitude()).isNotNull());
    }

    @Test
    void budgetFilterFindsSomeDemoVendors() {
        seeder(PASSWORD).run(null);
        clear();

        PageResponse<VendorSummaryResponse> page = queryService.listVendors(null, null,
                new BigDecimal("50000"), new BigDecimal("200000"), 0, 50);

        assertThat(page.totalElements()).isGreaterThan(0);
        assertThat(page.content()).allSatisfy(v -> assertThat(v.startingPrice())
                .isBetween(new BigDecimal("50000"), new BigDecimal("200000")));
    }

    @Test
    void doesNothingWithoutAPassword() {
        seeder("").run(null);
        seeder(null).run(null);
        clear();

        assertThat(vendorRepository.count()).isZero();
        assertThat(userService.existsByEmail("demo.vendor01@example.com")).isFalse();
        assertThat(userService.existsByEmail("demo.couple01@example.com")).isFalse();
    }

    @Test
    void doesNothingWithAShortPassword() {
        seeder("short1").run(null);
        clear();

        assertThat(vendorRepository.count()).isZero();
        assertThat(userService.existsByEmail("demo.vendor01@example.com")).isFalse();
    }

    @Test
    void skipsWhenADemoEmailIsAlreadyTaken() {
        userService.createUser("demo.vendor05@example.com", PASSWORD, "Someone Else", null, Role.VENDOR);

        seeder(PASSWORD).run(null);
        clear();

        assertThat(vendorRepository.count()).isZero();
        assertThat(userService.existsByEmail("demo.vendor01@example.com")).isFalse();
    }

    private DevVendorSeeder seeder(String password) {
        return new DevVendorSeeder(userService, vendorAccountService, categoryRepository, attributeRepository, vendorRepository,
                packageRepository, valueRepository, password);
    }

    private Optional<VendorAccountStatus> vendorStatus(String email) {
        return vendorAccountService.getStatus(userService.findAccountByEmail(email).orElseThrow().id());
    }

    private boolean verified(String email) {
        return userService.getById(userService.findAccountByEmail(email).orElseThrow().id()).emailVerified();
    }

    private CoupleNames coupleNames() {
        return userService.findCoupleNames(userService.findAccountByEmail("demo.couple01@example.com")
                .orElseThrow().id()).orElseThrow();
    }

    // Straight in the table, like an old database or a developer would have it
    private void setCoupleNames(String brideName, String groomName) {
        clear();
        entityManager.createNativeQuery("""
                UPDATE users SET bride_name = :bride, groom_name = :groom WHERE email = 'demo.couple01@example.com'
                """).setParameter("bride", brideName).setParameter("groom", groomName).executeUpdate();
        clear();
    }

    private void clear() {
        entityManager.flush();
        entityManager.clear();
    }

    private String phoneOf(String email) {
        return vendorRepository.findByUserId(userService.findAccountByEmail(email).orElseThrow().id())
                .orElseThrow().getPhone();
    }
}
