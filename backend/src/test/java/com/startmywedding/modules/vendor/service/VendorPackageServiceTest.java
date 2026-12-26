package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.booking.service.BookingCouplesAdapter;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.PackageCreateRequest;
import com.startmywedding.modules.vendor.dto.request.PackageUpdateRequest;
import com.startmywedding.modules.vendor.dto.response.PackageAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.VendorPackageResponse;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageEdit;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.PackageEditRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.adapter.FreePlanPackageLimit;

import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;

// Real service, validator, UserService and Spring's Validator against a throwaway MySQL (skipped without Docker).
// Each test runs in a transaction that is rolled back. The two-creates-at-once test is VendorPackageCreateLockTest.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(ValidationAutoConfiguration.class)
@Import({ JpaConfig.class, VendorPackageService.class, PackageAttributeValidator.class, FreePlanPackageLimit.class,
        UserService.class, PackageLookupService.class, BookingCouplesAdapter.class,
        VendorPackageServiceTest.Beans.class })
@Testcontainers(disabledWithoutDocker = true)
class VendorPackageServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Beans {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private VendorPackageService service;

    @Autowired
    private PackageLookup lookup;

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

    @Autowired
    private PackageEditRepository editRepository;

    @Autowired
    private PackageAttributeValidator packageValidator;

    @Autowired
    private UserService userService;

    // ---- approved vendors only ----

    @Test
    void vendorUserWithoutVendorRowIsNotApproved() {
        Long userId = insertUser("VENDOR");

        expectNotApproved(userId);
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void notApprovedVendorGets403OnEveryCall(VendorStatus status) {
        Vendor vendor = saveVendor(status);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);

        expectNotApproved(vendor.getUserId(), pkg.getId());
    }

    // ---- create ----

    @Test
    void createPublicPackageStartsAsDraftWithCleanValues() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        VendorPackageResponse first = service.create(vendor.getUserId(), publicRequest("  Gold  ",
                Map.of("coverage_hours", " 8 ", "album_included", "TRUE", "photo_count", " ")));
        VendorPackageResponse second = service.create(vendor.getUserId(), publicRequest("Silver",
                Map.of("coverage_hours", "6")));

        assertThat(first.name()).isEqualTo("Gold");
        assertThat(first.status()).isEqualTo(PackageStatus.DRAFT);
        assertThat(first.visibility()).isEqualTo(PackageVisibility.PUBLIC);
        assertThat(first.coupleUserId()).isNull();
        assertThat(first.locked()).isFalse();
        assertThat(first.price()).isEqualByComparingTo("85000");
        assertThat(first.advancePercent()).isEqualTo(15);
        assertThat(first.editsLeftThisMonth()).isNull();
        assertThat(first.createdAt()).isNotNull();
        assertThat(first.attributes()).extracting(PackageAttributeResponse::key, PackageAttributeResponse::value)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("coverage_hours", "8"),
                        org.assertj.core.groups.Tuple.tuple("album_included", "true"));
        assertThat(first.attributes().get(0).label()).isEqualTo("Coverage");
        assertThat(first.displayOrder()).isZero();
        assertThat(second.displayOrder()).isEqualTo(1);
    }

    @Test
    void createPrivatePackageForAnActiveCouple() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        insertBookingRequest(vendor, couple, "PENDING");

        VendorPackageResponse created = service.create(vendor.getUserId(), privateRequest(couple));

        assertThat(created.visibility()).isEqualTo(PackageVisibility.PRIVATE);
        assertThat(created.coupleUserId()).isEqualTo(couple);
        assertThat(created.status()).isEqualTo(PackageStatus.DRAFT);
        assertThat(created.coupleNames()).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = { "REJECTED", "CANCELLED", "COMPLETED" })
    void aRequestInAnyStatusLetsTheVendorMakeAPrivatePackage(String status) {
        // LP: couples who sent this vendor a request, with any status
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        insertBookingRequest(vendor, couple, status);

        assertThat(service.create(vendor.getUserId(), privateRequest(couple)).coupleUserId()).isEqualTo(couple);
    }

    @Test
    void vendorCantUseACoupleWhoNeverSentThemARequest() {
        // LP test 5: a request to ANOTHER vendor doesn't count either
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Vendor otherVendor = saveVendor(VendorStatus.APPROVED);
        Long stranger = insertUser("COUPLE");
        Long otherVendorsCouple = insertUser("COUPLE");
        insertBookingRequest(otherVendor, otherVendorsCouple, "PENDING");

        for (Long couple : List.of(stranger, otherVendorsCouple)) {
            assertThat(violations(() -> service.create(vendor.getUserId(), privateRequest(couple))))
                    .containsExactly(Map.entry("coupleUserId", ValidPackageValidator.UNKNOWN_COUPLE));
        }
        // Only the other vendor's request package exists; nothing was saved for ours
        assertThat(packageRepository.findAllOwned(vendor.getId())).isEmpty();
    }

    @Test
    void oldPrivatePackageWithoutARequestCanStillBeEdited() {
        // LP test 4: made before SMW-134, its couple never sent a request
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PRIVATE, couple, PackageStatus.PUBLISHED);

        VendorPackageResponse edited = edit(vendor, pkg);

        assertThat(edited.name()).isEqualTo("Edit");
        assertThat(edited.coupleUserId()).isEqualTo(couple);
    }

    @Test
    void coupleNamesOnlyOnPrivatePackages() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        entityManager.createNativeQuery("update users set bride_name = 'Nadee', groom_name = 'Kasun' where id = ?1")
                .setParameter(1, couple).executeUpdate();
        Long oldCouple = insertUser("COUPLE");
        savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        VendorPackage named = savePackage(vendor, PackageVisibility.PRIVATE, couple, PackageStatus.DRAFT);
        VendorPackage unnamed = savePackage(vendor, PackageVisibility.PRIVATE, oldCouple, PackageStatus.DRAFT);
        clear();

        List<VendorPackageResponse> list = service.list(vendor.getUserId());

        assertThat(list).filteredOn(p -> p.visibility() == PackageVisibility.PUBLIC)
                .allSatisfy(p -> assertThat(p.coupleNames()).isNull());
        assertThat(list).filteredOn(p -> p.id().equals(named.getId())).singleElement()
                .satisfies(p -> assertThat(p.coupleNames()).isEqualTo(new CoupleNames("Nadee", "Kasun")));
        // Old account: the object is there, the names are null (the frontend shows a clear text)
        assertThat(list).filteredOn(p -> p.id().equals(unnamed.getId())).singleElement()
                .satisfies(p -> assertThat(p.coupleNames()).isEqualTo(new CoupleNames(null, null)));
        assertThat(service.get(vendor.getUserId(), named.getId()).coupleNames())
                .isEqualTo(new CoupleNames("Nadee", "Kasun"));
    }

    @Test
    void listShowsTheRightNamesForTwoCouples() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long first = insertUser("COUPLE");
        Long second = insertUser("COUPLE");
        entityManager.createNativeQuery("update users set bride_name = 'Nadee', groom_name = 'Kasun' where id = ?1")
                .setParameter(1, first).executeUpdate();
        entityManager.createNativeQuery("update users set bride_name = 'Dilini', groom_name = 'Ruwan' where id = ?1")
                .setParameter(1, second).executeUpdate();
        VendorPackage forFirst = savePackage(vendor, PackageVisibility.PRIVATE, first, PackageStatus.PUBLISHED);
        VendorPackage forSecond = savePackage(vendor, PackageVisibility.PRIVATE, second, PackageStatus.PUBLISHED);
        clear();

        List<VendorPackageResponse> list = service.list(vendor.getUserId());

        assertThat(list).filteredOn(p -> p.id().equals(forFirst.getId())).singleElement()
                .satisfies(p -> assertThat(p.coupleNames()).isEqualTo(new CoupleNames("Nadee", "Kasun")));
        assertThat(list).filteredOn(p -> p.id().equals(forSecond.getId())).singleElement()
                .satisfies(p -> assertThat(p.coupleNames()).isEqualTo(new CoupleNames("Dilini", "Ruwan")));
    }

    @Test
    void unknownCoupleAndNotAnActiveCoupleGetTheSameMessage() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long vendorUser = insertUser("VENDOR");
        Long disabledCouple = insertUser("COUPLE");
        entityManager.createNativeQuery("update users set status = 'DISABLED' where id = ?1")
                .setParameter(1, disabledCouple).executeUpdate();
        // Even with a request, an inactive account is refused
        insertBookingRequest(vendor, disabledCouple, "PENDING");

        for (Long couple : List.of(999_999L, vendorUser, disabledCouple)) {
            assertThat(violations(() -> service.create(vendor.getUserId(), privateRequest(couple))))
                    .containsExactly(Map.entry("coupleUserId", ValidPackageValidator.UNKNOWN_COUPLE));
        }
        // The request helper made one public package; no private one was saved
        assertThat(packageRepository.findAllOwned(vendor.getId()))
                .noneMatch(p -> p.getVisibility() == PackageVisibility.PRIVATE);
    }

    @Test
    void invalidCreateSavesNothing() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        assertThat(violations(() -> service.create(vendor.getUserId(), publicRequest("Gold", Map.of()))))
                .containsOnlyKeys("attributes.coverage_hours");
        assertThat(packageRepository.findAllOwned(vendor.getId())).isEmpty();
    }

    @Test
    void limitCountsDraftUnpublishedAndPublishedPublicPackages() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);
        savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.UNPUBLISHED);
        savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);

        BadRequestException ex = catchThrowableOfType(BadRequestException.class,
                () -> service.create(vendor.getUserId(), publicRequest("Fourth", Map.of("coverage_hours", "8"))));

        assertThat(ex.getCode()).isEqualTo(PackageErrorCodes.PACKAGE_LIMIT_REACHED);
        assertThat(ex.getMessage()).isEqualTo("You have reached your limit of 3 public packages");
        assertThat(packageRepository.countPublicByVendorId(vendor.getId())).isEqualTo(3);
    }

    @Test
    void privatePackagesDontCountAndAreAllowedOverTheLimit() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        for (int i = 0; i < 3; i++) {
            savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        }
        savePackage(vendor, PackageVisibility.PRIVATE, insertUser("COUPLE"), PackageStatus.PUBLISHED);
        Long couple = insertUser("COUPLE");
        insertBookingRequest(vendor, couple, "PENDING");

        assertThat(service.create(vendor.getUserId(), privateRequest(couple)).id()).isNotNull();
    }

    @Test
    void deletingAPublicPackageFreesASlot() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage first = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);

        service.delete(vendor.getUserId(), first.getId());

        assertThat(service.create(vendor.getUserId(), publicRequest("New", Map.of("coverage_hours", "8"))).id())
                .isNotNull();
    }

    // ---- list and get ----

    @Test
    void listShowsOwnPackagesWithEditsLeft() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage draft = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);
        VendorPackage live = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        VendorPackage paused = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.UNPUBLISHED);
        VendorPackage priv = savePackage(vendor, PackageVisibility.PRIVATE, insertUser("COUPLE"),
                PackageStatus.PUBLISHED);
        VendorPackage gone = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        softDelete(gone);
        savePackage(saveVendor(VendorStatus.APPROVED), PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        service.update(vendor.getUserId(), live.getId(), updateRequest("Live v2", Map.of("coverage_hours", "9")));
        clear();

        List<VendorPackageResponse> list = service.list(vendor.getUserId());

        assertThat(list).extracting(VendorPackageResponse::id)
                .containsExactly(draft.getId(), live.getId(), paused.getId(), priv.getId());
        assertThat(list).extracting(VendorPackageResponse::editsLeftThisMonth).containsExactly(null, 1, 2, null);
        assertThat(list.get(1).attributes()).extracting(PackageAttributeResponse::value).containsExactly("9");
    }

    @Test
    void getReturnsOwnPackage() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        clear();

        VendorPackageResponse found = service.get(vendor.getUserId(), pkg.getId());

        assertThat(found.id()).isEqualTo(pkg.getId());
        assertThat(found.editsLeftThisMonth()).isEqualTo(2);
    }

    @Test
    void anotherVendorsPackageIsNotFoundEverywhere() {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        Vendor other = saveVendor(VendorStatus.APPROVED);
        VendorPackage theirs = savePackage(other, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        Long me = mine.getUserId();
        Long id = theirs.getId();

        expectNotFound(() -> service.get(me, id));
        expectNotFound(() -> service.update(me, id, updateRequest("Mine now", Map.of("coverage_hours", "8"))));
        expectNotFound(() -> service.delete(me, id));
        expectNotFound(() -> service.publish(me, id));
        expectNotFound(() -> service.unpublish(me, id));
        clear();
        VendorPackage untouched = packageRepository.findById(id).orElseThrow();
        assertThat(untouched.getName()).isEqualTo("Package");
        assertThat(untouched.getStatus()).isEqualTo(PackageStatus.PUBLISHED);
    }

    @Test
    void unknownAndDeletedPackagesAreNotFound() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        softDelete(pkg);

        expectNotFound(() -> service.get(vendor.getUserId(), 999_999L));
        expectNotFound(() -> service.get(vendor.getUserId(), pkg.getId()));
        expectNotFound(() -> service.delete(vendor.getUserId(), pkg.getId()));
    }

    // ---- update and the 2 edits a month ----

    @Test
    void updateReplacesFieldsAndAllValues() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackageResponse created = service.create(vendor.getUserId(), publicRequest("Gold",
                Map.of("coverage_hours", "8", "album_included", "true")));

        VendorPackageResponse updated = service.update(vendor.getUserId(), created.id(),
                new PackageUpdateRequest("Platinum", "  ", new BigDecimal("120000.50"), 20,
                        Map.of("coverage_hours", "10", "photo_count", "400")));

        assertThat(updated.name()).isEqualTo("Platinum");
        assertThat(updated.description()).isNull();
        assertThat(updated.price()).isEqualByComparingTo("120000.50");
        assertThat(updated.advancePercent()).isEqualTo(20);
        assertThat(updated.attributes()).extracting(PackageAttributeResponse::key, PackageAttributeResponse::value)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("coverage_hours", "10"),
                        org.assertj.core.groups.Tuple.tuple("photo_count", "400"));
        assertThat(updated.visibility()).isEqualTo(PackageVisibility.PUBLIC);
    }

    @Test
    void draftEditsDontCount() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);

        for (int i = 0; i < 4; i++) {
            assertThat(edit(vendor, pkg).editsLeftThisMonth()).isNull();
        }
        assertThat(editCount(pkg)).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = PackageStatus.class, names = { "PUBLISHED", "UNPUBLISHED" })
    void livePublicPackageCanBeEditedTwiceAMonth(PackageStatus status) {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, status);

        assertThat(edit(vendor, pkg).editsLeftThisMonth()).isEqualTo(1);
        assertThat(edit(vendor, pkg).editsLeftThisMonth()).isZero();
        BadRequestException ex = catchThrowableOfType(BadRequestException.class,
                () -> service.update(vendor.getUserId(), pkg.getId(), updateRequest("Third", Map.of("coverage_hours", "3"))));

        assertThat(ex.getCode()).isEqualTo(PackageErrorCodes.PACKAGE_EDIT_LIMIT_REACHED);
        assertThat(ex.getMessage()).isEqualTo("This package was already edited 2 times this month");
        assertThat(editCount(pkg)).isEqualTo(2);
        clear();
        assertThat(packageRepository.findById(pkg.getId()).orElseThrow().getName()).isEqualTo("Edit");
    }

    @Test
    void privatePackageEditsDontCount() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PRIVATE, insertUser("COUPLE"),
                PackageStatus.PUBLISHED);

        for (int i = 0; i < 3; i++) {
            assertThat(edit(vendor, pkg).editsLeftThisMonth()).isNull();
        }
        assertThat(editCount(pkg)).isZero();
    }

    @Test
    void failedValidationDoesntUseAnEdit() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);

        assertThatThrownBy(() -> service.update(vendor.getUserId(), pkg.getId(), updateRequest("Bad", Map.of())))
                .isInstanceOf(ConstraintViolationException.class);

        assertThat(editCount(pkg)).isZero();
    }

    @Test
    void publishAndUnpublishDontCountAsEdits() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);

        service.publish(vendor.getUserId(), pkg.getId());
        service.unpublish(vendor.getUserId(), pkg.getId());
        service.publish(vendor.getUserId(), pkg.getId());

        assertThat(editCount(pkg)).isZero();
    }

    // The month is Asia/Colombo (UTC+5:30): 1 Dec starts at 30 Nov 18:30 UTC
    @Test
    void editsJustAfterColomboMidnightCountForTheNewMonth() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        insertEdit(pkg, "2026-11-30 18:31:00");
        insertEdit(pkg, "2026-11-30 18:45:00");
        VendorPackageService onFirstOfDecember = serviceAt("2026-11-30T19:00:00Z");

        BadRequestException ex = catchThrowableOfType(BadRequestException.class, () -> onFirstOfDecember
                .update(vendor.getUserId(), pkg.getId(), updateRequest("Third", Map.of("coverage_hours", "3"))));

        assertThat(ex.getCode()).isEqualTo(PackageErrorCodes.PACKAGE_EDIT_LIMIT_REACHED);
    }

    @Test
    void editsJustBeforeColomboMidnightBelongToTheOldMonth() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        insertEdit(pkg, "2026-11-30 17:00:00");
        insertEdit(pkg, "2026-11-30 18:29:59");
        VendorPackageService onFirstOfDecember = serviceAt("2026-11-30T19:00:00Z");

        assertThat(onFirstOfDecember.get(vendor.getUserId(), pkg.getId()).editsLeftThisMonth()).isEqualTo(2);
        assertThat(onFirstOfDecember.update(vendor.getUserId(), pkg.getId(),
                updateRequest("Allowed", Map.of("coverage_hours", "3"))).name()).isEqualTo("Allowed");
    }

    // ---- locked ----

    @Test
    void lockedPackageCantBeEditedOrDeletedButCanBeUnpublishedAndRepublished() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        pkg.setLocked(true);
        packageRepository.saveAndFlush(pkg);

        BadRequestException onUpdate = catchThrowableOfType(BadRequestException.class, () -> service
                .update(vendor.getUserId(), pkg.getId(), updateRequest("Changed", Map.of("coverage_hours", "3"))));
        BadRequestException onDelete = catchThrowableOfType(BadRequestException.class,
                () -> service.delete(vendor.getUserId(), pkg.getId()));

        assertThat(onUpdate.getCode()).isEqualTo(PackageErrorCodes.PACKAGE_LOCKED);
        assertThat(onDelete.getCode()).isEqualTo(PackageErrorCodes.PACKAGE_LOCKED);
        assertThat(service.unpublish(vendor.getUserId(), pkg.getId()).status()).isEqualTo(PackageStatus.UNPUBLISHED);
        assertThat(service.publish(vendor.getUserId(), pkg.getId()).status()).isEqualTo(PackageStatus.PUBLISHED);
        clear();
        VendorPackage reloaded = packageRepository.findById(pkg.getId()).orElseThrow();
        assertThat(reloaded.getName()).isEqualTo("Package");
        assertThat(reloaded.getDeletedAt()).isNull();
        assertThat(editCount(pkg)).isZero();
    }

    // ---- delete ----

    @Test
    void deleteIsSoftAndPackageLookupStillSeesIt() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);

        service.delete(vendor.getUserId(), pkg.getId());
        clear();

        assertThat(service.list(vendor.getUserId())).isEmpty();
        expectNotFound(() -> service.get(vendor.getUserId(), pkg.getId()));
        PackageForTask forTask = lookup.findForTask(pkg.getId(), null).orElseThrow();
        assertThat(forTask.deleted()).isTrue();
        assertThat(forTask.vendorApproved()).isTrue();
    }

    // ---- publish / unpublish ----

    @Test
    void publishAndUnpublishMoveTheStatus() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);
        Long me = vendor.getUserId();

        // unpublishing a draft leaves it a draft
        assertThat(service.unpublish(me, pkg.getId()).status()).isEqualTo(PackageStatus.DRAFT);
        assertThat(service.publish(me, pkg.getId()).status()).isEqualTo(PackageStatus.PUBLISHED);
        assertThat(service.publish(me, pkg.getId()).status()).isEqualTo(PackageStatus.PUBLISHED);
        assertThat(service.unpublish(me, pkg.getId()).status()).isEqualTo(PackageStatus.UNPUBLISHED);
        assertThat(service.unpublish(me, pkg.getId()).status()).isEqualTo(PackageStatus.UNPUBLISHED);
        assertThat(service.publish(me, pkg.getId()).status()).isEqualTo(PackageStatus.PUBLISHED);
    }

    // ---- helpers ----

    private void expectNotApproved(Long userId) {
        expectNotApproved(userId, 1L);
    }

    private void expectNotApproved(Long userId, Long packageId) {
        List<Runnable> calls = List.of(
                () -> service.list(userId),
                () -> service.get(userId, packageId),
                () -> service.create(userId, publicRequest("Gold", Map.of("coverage_hours", "8"))),
                () -> service.update(userId, packageId, updateRequest("Gold", Map.of("coverage_hours", "8"))),
                () -> service.delete(userId, packageId),
                () -> service.publish(userId, packageId),
                () -> service.unpublish(userId, packageId));
        for (Runnable call : calls) {
            ForbiddenException ex = catchThrowableOfType(ForbiddenException.class, call::run);
            assertThat(ex).isNotNull();
            assertThat(ex.getCode()).isEqualTo(PackageErrorCodes.VENDOR_NOT_APPROVED);
        }
    }

    private static void expectNotFound(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(ResourceNotFoundException.class).hasMessage("Package not found");
    }

    private static Map<String, String> violations(Runnable call) {
        ConstraintViolationException ex = catchThrowableOfType(ConstraintViolationException.class, call::run);
        assertThat(ex).as("expected validation errors").isNotNull();
        Map<String, String> result = new java.util.LinkedHashMap<>();
        for (ConstraintViolation<?> v : ex.getConstraintViolations()) {
            String path = v.getPropertyPath().toString();
            result.put(path.startsWith("data.") ? path.substring(5) : path, v.getMessage());
        }
        return result;
    }

    private VendorPackageResponse edit(Vendor vendor, VendorPackage pkg) {
        return service.update(vendor.getUserId(), pkg.getId(), updateRequest("Edit", Map.of("coverage_hours", "5")));
    }

    private VendorPackageService serviceAt(String instant) {
        return new VendorPackageService(vendorRepository, packageRepository, valueRepository, editRepository,
                attributeRepository, packageValidator, new FreePlanPackageLimit(), userService,
                Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private long editCount(VendorPackage pkg) {
        return ((Number) entityManager.createNativeQuery("select count(*) from package_edit where package_id = ?1")
                .setParameter(1, pkg.getId()).getSingleResult()).longValue();
    }

    // Saved normally, then moved back in time through JPA, so the Instant is stored exactly like the app does
    private void insertEdit(VendorPackage pkg, String utc) {
        PackageEdit edit = new PackageEdit();
        edit.setVendorPackage(pkg);
        edit = editRepository.saveAndFlush(edit);
        entityManager.createQuery("update PackageEdit e set e.createdAt = :at where e.id = :id")
                .setParameter("at", Instant.parse(utc.replace(' ', 'T') + "Z"))
                .setParameter("id", edit.getId())
                .executeUpdate();
    }

    private static PackageCreateRequest publicRequest(String name, Map<String, String> values) {
        return new PackageCreateRequest(name, "Full day", new BigDecimal("85000"), 15, PackageVisibility.PUBLIC, null,
                values);
    }

    private static PackageCreateRequest privateRequest(Long couple) {
        return new PackageCreateRequest("Just for you", null, new BigDecimal("40000"), 10, PackageVisibility.PRIVATE,
                couple, Map.of("coverage_hours", "4"));
    }

    private static PackageUpdateRequest updateRequest(String name, Map<String, String> values) {
        return new PackageUpdateRequest(name, null, new BigDecimal("90000"), 15, values);
    }

    private void clear() {
        entityManager.flush();
        entityManager.clear();
    }

    // Plain SQL insert, so the test doesn't use the user module's entity or repository.
    private Long insertUser(String role) {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', ?1, 'Test User', now(6), now(6))
                """)
                .setParameter(1, role)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private Vendor saveVendor(VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(categoryRepository.findByCode("PHOTOGRAPHER").orElseThrow());
        vendor.setBusinessName("Test Vendor");
        vendor.setDistrict(District.COLOMBO);
        vendor.setStatus(status);
        return vendorRepository.saveAndFlush(vendor);
    }

    private VendorPackage savePackage(Vendor vendor, PackageVisibility visibility, Long couple, PackageStatus status) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName("Package");
        pkg.setPrice(new BigDecimal("50000"));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(visibility);
        pkg.setCustomForCoupleId(couple);
        pkg.setStatus(status);
        return packageRepository.saveAndFlush(pkg);
    }

    // Plain SQL booking row (the booking module's table), on a new public package of this vendor
    private void insertBookingRequest(Vendor vendor, Long couple, String status) {
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        entityManager.createNativeQuery("""
                insert into booking (couple_user_id, package_id, vendor_id, status, package_name, price,
                    booking_fee_percent, booking_fee, vendor_business_name, category_code, wedding_date,
                    cancelled_by, created_at, updated_at)
                values (?1, ?2, ?3, ?4, 'Package', 50000, 15, 7500, 'Test Vendor', 'PHOTOGRAPHER', '2027-03-20',
                    ?5, now(6), now(6))
                """)
                .setParameter(1, couple)
                .setParameter(2, pkg.getId())
                .setParameter(3, vendor.getId())
                .setParameter(4, status)
                .setParameter(5, "CANCELLED".equals(status) ? "COUPLE" : null)
                .executeUpdate();
    }

    private void softDelete(VendorPackage pkg) {
        pkg.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(pkg);
    }
}
