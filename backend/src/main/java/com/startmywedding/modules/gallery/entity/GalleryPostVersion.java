package com.startmywedding.modules.gallery.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;
import com.startmywedding.modules.vendor.entity.District;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * What the couple submitted at one moment (SMW-137). The content never changes: an edit makes a new version
 * with a new id, so an admin can't approve something they haven't seen. At most one APPROVED and one waiting
 * or rejected version per post (unique key).
 */
@Getter
@Setter
@Entity
@Table(name = "gallery_post_version")
public class GalleryPostVersion extends BaseEntity {

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private GalleryVersionStatus status = GalleryVersionStatus.PENDING;

    @Column(name = "bride_name", nullable = false, length = 60, updatable = false)
    private String brideName;

    @Column(name = "groom_name", nullable = false, length = 60, updatable = false)
    private String groomName;

    @Column(name = "wedding_date", nullable = false, updatable = false)
    private LocalDate weddingDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "district", nullable = false, length = 30, updatable = false)
    private District district;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "style", nullable = false, length = 20, updatable = false)
    private WeddingStyle style;

    // The couple's own text, never logged
    @Column(name = "story", nullable = false, length = 2000, updatable = false)
    private String story;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    // GalleryPhoto ids in order; the first is the cover
    @ElementCollection
    @CollectionTable(name = "gallery_version_photo", joinColumns = @JoinColumn(name = "version_id"))
    @OrderColumn(name = "position", nullable = false)
    @Column(name = "photo_id", nullable = false)
    private List<Long> photoIds = new ArrayList<>();
}
