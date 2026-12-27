package com.startmywedding.modules.vendor.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorPortfolioPhoto;

import jakarta.persistence.EntityManager;

// SMW-122 table on a throwaway MySQL (skipped if Docker isn't running). Flyway + ddl-auto=validate run too.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class VendorPortfolioPhotoRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorPortfolioPhotoRepository photoRepository;

    @Test
    void savesPhotoAndReadsItBack() {
        Vendor vendor = saveVendor();
        VendorPortfolioPhoto withCaption = photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/a.jpg", "Kandy"));
        VendorPortfolioPhoto noCaption = photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/b.png", null));
        entityManager.clear();

        VendorPortfolioPhoto found = photoRepository.findById(withCaption.getId()).orElseThrow();
        assertThat(found.getVendorId()).isEqualTo(vendor.getId());
        assertThat(found.getStorageKey()).isEqualTo("portfolio/a.jpg");
        assertThat(found.getCaption()).isEqualTo("Kandy");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(photoRepository.findById(noCaption.getId()).orElseThrow().getCaption()).isNull();
    }

    @Test
    void listsByCreatedAtThenId() {
        Vendor vendor = saveVendor();
        VendorPortfolioPhoto newest = photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/1.jpg", null));
        VendorPortfolioPhoto tieFirst = photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/2.jpg", null));
        VendorPortfolioPhoto tieSecond = photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/3.jpg", null));
        // Two photos with the very same time: id decides
        setCreatedAt(newest, "2026-12-20 10:00:00.000000");
        setCreatedAt(tieFirst, "2026-12-01 09:00:00.000000");
        setCreatedAt(tieSecond, "2026-12-01 09:00:00.000000");
        entityManager.clear();

        assertThat(photoRepository.findByVendorIdOrderByCreatedAtAscIdAsc(vendor.getId()))
                .extracting(VendorPortfolioPhoto::getId)
                .containsExactly(tieFirst.getId(), tieSecond.getId(), newest.getId());
    }

    @Test
    void countsAndListsOnlyTheVendorsOwnPhotos() {
        Vendor mine = saveVendor();
        Vendor other = saveVendor();
        photoRepository.saveAndFlush(newPhoto(mine, "portfolio/m1.jpg", null));
        photoRepository.saveAndFlush(newPhoto(mine, "portfolio/m2.jpg", null));
        photoRepository.saveAndFlush(newPhoto(other, "portfolio/o1.jpg", null));

        assertThat(photoRepository.countByVendorId(mine.getId())).isEqualTo(2);
        assertThat(photoRepository.countByVendorId(other.getId())).isEqualTo(1);
        assertThat(photoRepository.countByVendorId(saveVendor().getId())).isZero();
        assertThat(photoRepository.findByVendorIdOrderByCreatedAtAscIdAsc(mine.getId()))
                .extracting(VendorPortfolioPhoto::getStorageKey)
                .containsExactly("portfolio/m1.jpg", "portfolio/m2.jpg");
    }

    @Test
    void findsAPhotoOnlyForItsOwnVendor() {
        Vendor mine = saveVendor();
        Vendor other = saveVendor();
        VendorPortfolioPhoto photo = photoRepository.saveAndFlush(newPhoto(mine, "portfolio/own.jpg", null));

        assertThat(photoRepository.findByIdAndVendorId(photo.getId(), mine.getId())).isPresent();
        assertThat(photoRepository.findByIdAndVendorId(photo.getId(), other.getId())).isEmpty();
        assertThat(photoRepository.findByIdAndVendorId(999_999L, mine.getId())).isEmpty();
    }

    @Test
    void sameStorageKeyTwiceIsRejectedByTheDatabase() {
        Vendor vendor = saveVendor();
        photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/same.jpg", null));

        assertThatThrownBy(() -> photoRepository.saveAndFlush(newPhoto(vendor, "portfolio/same.jpg", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void blankCaptionIsRejectedByTheDatabase() {
        VendorPortfolioPhoto photo = newPhoto(saveVendor(), "portfolio/blank.jpg", "   ");

        assertThatThrownBy(() -> photoRepository.saveAndFlush(photo))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void photoForUnknownVendorIsRejectedByTheDatabase() {
        VendorPortfolioPhoto photo = new VendorPortfolioPhoto();
        photo.setVendorId(999_999L);
        photo.setStorageKey("portfolio/nobody.jpg");

        assertThatThrownBy(() -> photoRepository.saveAndFlush(photo))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private VendorPortfolioPhoto newPhoto(Vendor vendor, String key, String caption) {
        VendorPortfolioPhoto photo = new VendorPortfolioPhoto();
        photo.setVendorId(vendor.getId());
        photo.setStorageKey(key);
        photo.setCaption(caption);
        return photo;
    }

    // A plain text time, so no time zone conversion gets in the way
    private void setCreatedAt(VendorPortfolioPhoto photo, String time) {
        entityManager.createNativeQuery("update vendor_portfolio_photo set created_at = ?1 where id = ?2")
                .setParameter(1, time)
                .setParameter(2, photo.getId())
                .executeUpdate();
    }

    private Vendor saveVendor() {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(saveCategory());
        vendor.setBusinessName("Test Vendor");
        vendor.setDistrict(District.KANDY);
        return vendorRepository.saveAndFlush(vendor);
    }

    // Test-only code, so it doesn't clash with the seeded categories
    private VendorCategory saveCategory() {
        return categoryRepository.findByCode("TEST_PHOTO").orElseGet(() -> {
            VendorCategory category = new VendorCategory();
            category.setCode("TEST_PHOTO");
            category.setName("Test Photo");
            return categoryRepository.saveAndFlush(category);
        });
    }

    // Plain SQL insert, so the test doesn't use the user module's entity or repository
    private Long insertUser(String role) {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', ?1, 'Test User', now(6), now(6))
                """)
                .setParameter(1, role)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }
}
