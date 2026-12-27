-- SMW-122: a vendor's portfolio photos (max 12, checked by the service).
-- Must match modules/vendor/entity/VendorPortfolioPhoto.java (Hibernate validates it at startup).
CREATE TABLE vendor_portfolio_photo (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    vendor_id   BIGINT       NOT NULL,
    -- Only the storage key, never the URL (it expires)
    storage_key VARCHAR(255) NOT NULL,
    -- NULL when the vendor wrote nothing; an empty caption is saved as NULL
    caption     VARCHAR(100) NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_vendor_portfolio_photo PRIMARY KEY (id),
    CONSTRAINT uk_vendor_portfolio_photo_key UNIQUE (storage_key),
    -- Default RESTRICT, like the other vendor tables
    CONSTRAINT fk_vendor_portfolio_photo_vendor FOREIGN KEY (vendor_id) REFERENCES vendor (id),
    CONSTRAINT chk_vendor_portfolio_photo_caption CHECK (caption IS NULL OR CHAR_LENGTH(TRIM(caption)) > 0),
    -- A vendor's photos in upload order (InnoDB adds id to the index, so created_at, id is covered)
    INDEX idx_vendor_portfolio_photo_vendor (vendor_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
