package com.startmywedding.modules.gallery.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * An uploaded photo (SMW-137). Only the storage key is saved: URLs expire.
 */
@Getter
@Setter
@Entity
@Table(name = "gallery_photo")
public class GalleryPhoto extends BaseEntity {

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "storage_key", nullable = false, length = 255, updatable = false)
    private String storageKey;
}
