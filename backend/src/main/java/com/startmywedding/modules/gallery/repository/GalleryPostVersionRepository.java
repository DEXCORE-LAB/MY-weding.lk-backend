package com.startmywedding.modules.gallery.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.gallery.entity.GalleryPostVersion;
import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;

public interface GalleryPostVersionRepository extends JpaRepository<GalleryPostVersion, Long> {

    // At most two: the public one and the waiting or rejected one
    List<GalleryPostVersion> findByPostId(Long postId);

    Page<GalleryPostVersion> findByStatus(GalleryVersionStatus status, Pageable pageable);

    // Only for APPROVED: the unique key allows one per post
    Optional<GalleryPostVersion> findByPostIdAndStatus(Long postId, GalleryVersionStatus status);

    // Only the id, so the version itself is read after the lock
    @Query("select v.postId from GalleryPostVersion v where v.id = :id")
    Optional<Long> findPostId(@Param("id") Long id);

    // The first photo of each version in one query
    @Query("""
            select new com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository$Cover(
                v.id, p.storageKey)
            from GalleryPostVersion v join v.photoIds photoId join GalleryPhoto p on p.id = photoId
            where v.id in :versionIds and index(photoId) = 0
            """)
    List<Cover> findCovers(@Param("versionIds") Collection<Long> versionIds);

    record Cover(Long versionId, String storageKey) {
    }
}
