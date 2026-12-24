package com.startmywedding.modules.gallery.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A couple's one gallery post (SMW-137). The content is in GalleryPostVersion; without a version there's no
 * post yet, only uploaded photos. Every change locks this row first.
 * Table created by V202612251000__gallery_create_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "gallery_post")
public class GalleryPost extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;
}
