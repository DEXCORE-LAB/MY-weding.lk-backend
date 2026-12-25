package com.startmywedding.modules.gallery.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.gallery.entity.GalleryPost;

import jakarta.persistence.LockModeType;

public interface GalleryPostRepository extends JpaRepository<GalleryPost, Long> {

    Optional<GalleryPost> findByCoupleUserId(Long coupleUserId);

    // One statement, so two first uploads at once can't both insert. Also locks the row until the commit
    @Modifying
    @Query(value = """
            INSERT INTO gallery_post (couple_user_id, created_at, updated_at) VALUES (:coupleUserId, :now, :now)
            ON DUPLICATE KEY UPDATE couple_user_id = couple_user_id
            """, nativeQuery = true)
    void createIfMissing(@Param("coupleUserId") Long coupleUserId, @Param("now") Instant now);

    // SELECT ... FOR UPDATE: every change to a couple's post waits for the one before. Take it before other reads
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from GalleryPost p where p.coupleUserId = :coupleUserId")
    Optional<GalleryPost> findByCoupleUserIdForUpdate(@Param("coupleUserId") Long coupleUserId);

    // The same lock for an admin's review
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from GalleryPost p where p.id = :id")
    Optional<GalleryPost> findByIdForUpdate(@Param("id") Long id);

    // The database deletes its versions and photo rows too (ON DELETE CASCADE)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GalleryPost p where p.id = :id")
    void deleteWithContent(@Param("id") Long id);
}
