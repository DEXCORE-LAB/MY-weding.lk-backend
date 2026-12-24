package com.startmywedding.modules.gallery.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.gallery.entity.GalleryPostVersion;

public interface GalleryPostVersionRepository extends JpaRepository<GalleryPostVersion, Long> {

    // At most two: the public one and the waiting or rejected one
    List<GalleryPostVersion> findByPostId(Long postId);
}
