-- SMW-59: vendor packages, their category field values, and the edit log for the 2 edits per month rule.
-- Must match VendorPackage.java, PackageAttributeValue.java and PackageEdit.java (Hibernate validates it at startup).
CREATE TABLE vendor_package (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    vendor_id            BIGINT         NOT NULL,
    name                 VARCHAR(120)   NOT NULL,
    description          TEXT           NULL,
    price                DECIMAL(12, 2) NOT NULL,
    advance_percent      TINYINT        NOT NULL,
    visibility           VARCHAR(10)    NOT NULL,
    custom_for_couple_id BIGINT         NULL,
    base_package_id      BIGINT         NULL,
    status               VARCHAR(20)    NOT NULL DEFAULT 'DRAFT',
    locked               BOOLEAN        NOT NULL DEFAULT FALSE,
    display_order        INT            NOT NULL DEFAULT 0,
    deleted_at           DATETIME(6)    NULL,
    created_at           DATETIME(6)    NOT NULL,
    updated_at           DATETIME(6)    NOT NULL,
    CONSTRAINT pk_vendor_package PRIMARY KEY (id),
    -- No ON DELETE actions: MySQL doesn't allow them on columns used in a CHECK
    CONSTRAINT fk_vendor_package_vendor FOREIGN KEY (vendor_id) REFERENCES vendor (id),
    CONSTRAINT fk_vendor_package_couple FOREIGN KEY (custom_for_couple_id) REFERENCES users (id),
    CONSTRAINT fk_vendor_package_base FOREIGN KEY (base_package_id) REFERENCES vendor_package (id),
    CONSTRAINT chk_vendor_package_advance CHECK (advance_percent BETWEEN 10 AND 20),
    CONSTRAINT chk_vendor_package_price CHECK (price > 0),
    CONSTRAINT chk_vendor_package_visibility CHECK (
        (visibility = 'PRIVATE' AND custom_for_couple_id IS NOT NULL)
        OR (visibility = 'PUBLIC' AND custom_for_couple_id IS NULL)
    ),
    INDEX idx_vendor_package_vendor (vendor_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE package_attribute_value (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    package_id   BIGINT       NOT NULL,
    attribute_id BIGINT       NOT NULL,
    attr_value   VARCHAR(255) NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,
    CONSTRAINT pk_package_attribute_value PRIMARY KEY (id),
    -- Also serves as the index for package_id lookups
    CONSTRAINT uk_package_attribute_value_package_attribute UNIQUE (package_id, attribute_id),
    CONSTRAINT fk_package_attribute_value_package FOREIGN KEY (package_id) REFERENCES vendor_package (id),
    CONSTRAINT fk_package_attribute_value_attribute FOREIGN KEY (attribute_id) REFERENCES category_attribute (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- created_at is the edit time
CREATE TABLE package_edit (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    package_id BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_package_edit PRIMARY KEY (id),
    CONSTRAINT fk_package_edit_package FOREIGN KEY (package_id) REFERENCES vendor_package (id),
    INDEX idx_package_edit_package_created (package_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
