package com.startmywedding.modules.gallery.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.gallery.entity.GalleryPhoto;

public interface GalleryPhotoRepository extends JpaRepository<GalleryPhoto, Long> {

    List<GalleryPhoto> findByPostId(Long postId);

    // Empty for another couple's photo, so the API answers 404
    Optional<GalleryPhoto> findByIdAndPostId(Long id, Long postId);

    int countByPostId(Long postId);
}
