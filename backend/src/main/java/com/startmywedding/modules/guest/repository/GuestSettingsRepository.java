package com.startmywedding.modules.guest.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.guest.entity.GuestSettings;

/**
 * Only the guest module uses this.
 */
public interface GuestSettingsRepository extends JpaRepository<GuestSettings, Long> {

    Optional<GuestSettings> findByCoupleUserId(Long coupleUserId);

    // One statement, so two saves at the same moment can't make two rows or fail on the unique key.
    @Modifying(clearAutomatically = true)
    @Query(value = """
            INSERT INTO guest_settings (couple_user_id, total_chairs, created_at, updated_at)
            VALUES (:coupleUserId, :totalChairs, :now, :now)
            ON DUPLICATE KEY UPDATE total_chairs = :totalChairs, updated_at = :now
            """, nativeQuery = true)
    void saveTotalChairs(@Param("coupleUserId") Long coupleUserId, @Param("totalChairs") Integer totalChairs,
            @Param("now") Instant now);
}
