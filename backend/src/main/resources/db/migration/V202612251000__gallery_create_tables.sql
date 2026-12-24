-- SMW-137: wedding gallery. One post per couple; every save is a new version that waits for an admin.
-- Must match modules/gallery/entity (Hibernate validates it at startup).

-- Also created by a couple's first photo upload, so a row without versions means "no post yet"
CREATE TABLE gallery_post (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT      NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    updated_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_gallery_post PRIMARY KEY (id),
    CONSTRAINT uk_gallery_post_couple UNIQUE (couple_user_id),
    CONSTRAINT fk_gallery_post_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Names, date and district are copies from when the couple submitted, so nothing public changes without a review
CREATE TABLE gallery_post_version (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    post_id             BIGINT        NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    bride_name          VARCHAR(60)   NOT NULL,
    groom_name          VARCHAR(60)   NOT NULL,
    wedding_date        DATE          NOT NULL,
    -- Same codes as vendor.district (vendor module's District enum)
    district            VARCHAR(30)   NOT NULL,
    style               VARCHAR(20)   NOT NULL,
    story               VARCHAR(2000) NOT NULL,
    reject_reason       VARCHAR(500)  NULL,
    reviewed_by_user_id BIGINT        NULL,
    reviewed_at         DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    -- 1 = the public version, 0 = waiting or rejected. The unique key allows one of each per post
    live_flag           TINYINT GENERATED ALWAYS AS (CASE WHEN status = 'APPROVED' THEN 1 ELSE 0 END) STORED,
    CONSTRAINT pk_gallery_post_version PRIMARY KEY (id),
    CONSTRAINT fk_gallery_post_version_post FOREIGN KEY (post_id) REFERENCES gallery_post (id) ON DELETE CASCADE,
    CONSTRAINT fk_gallery_post_version_reviewer FOREIGN KEY (reviewed_by_user_id) REFERENCES users (id)
        ON DELETE SET NULL,
    CONSTRAINT uk_gallery_post_version_live UNIQUE (post_id, live_flag),
    CONSTRAINT chk_gallery_post_version_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_gallery_post_version_reviewed CHECK ((status = 'PENDING') = (reviewed_at IS NULL)),
    CONSTRAINT chk_gallery_post_version_reason CHECK ((status = 'REJECTED') = (reject_reason IS NOT NULL)),
    -- Admin queue by submit time, public list by approval time
    INDEX idx_gallery_post_version_queue (status, created_at),
    INDEX idx_gallery_post_version_public (status, reviewed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Only the storage key, never the URL (it expires)
CREATE TABLE gallery_photo (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    post_id     BIGINT       NOT NULL,
    storage_key VARCHAR(255) NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_gallery_photo PRIMARY KEY (id),
    CONSTRAINT uk_gallery_photo_key UNIQUE (storage_key),
    CONSTRAINT fk_gallery_photo_post FOREIGN KEY (post_id) REFERENCES gallery_post (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- A version's photos in order, 0 = the cover. An edit can reuse photos of the public version
CREATE TABLE gallery_version_photo (
    version_id BIGINT NOT NULL,
    position   INT    NOT NULL,
    photo_id   BIGINT NOT NULL,
    CONSTRAINT pk_gallery_version_photo PRIMARY KEY (version_id, position),
    CONSTRAINT uk_gallery_version_photo UNIQUE (version_id, photo_id),
    CONSTRAINT fk_gallery_version_photo_version FOREIGN KEY (version_id) REFERENCES gallery_post_version (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_gallery_version_photo_photo FOREIGN KEY (photo_id) REFERENCES gallery_photo (id)
        ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
