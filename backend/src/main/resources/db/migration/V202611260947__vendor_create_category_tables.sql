-- SMW-59: vendor categories and the extra package fields each category needs (seed data comes in SMW-60).
-- Must match modules/vendor/entity/VendorCategory.java and CategoryAttribute.java (Hibernate validates it at startup).
CREATE TABLE vendor_category (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    code          VARCHAR(40)  NOT NULL,
    name          VARCHAR(80)  NOT NULL,
    description   VARCHAR(255) NULL,
    display_order INT          NOT NULL DEFAULT 0,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    CONSTRAINT pk_vendor_category PRIMARY KEY (id),
    CONSTRAINT uk_vendor_category_code UNIQUE (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE category_attribute (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    category_id   BIGINT      NOT NULL,
    attr_key      VARCHAR(50) NOT NULL,
    label         VARCHAR(80) NOT NULL,
    data_type     VARCHAR(20) NOT NULL,
    unit          VARCHAR(20) NULL,
    required      BOOLEAN     NOT NULL DEFAULT FALSE,
    display_order INT         NOT NULL DEFAULT 0,
    created_at    DATETIME(6) NOT NULL,
    updated_at    DATETIME(6) NOT NULL,
    CONSTRAINT pk_category_attribute PRIMARY KEY (id),
    -- Also serves as the index for category_id lookups
    CONSTRAINT uk_category_attribute_category_key UNIQUE (category_id, attr_key),
    CONSTRAINT fk_category_attribute_category FOREIGN KEY (category_id) REFERENCES vendor_category (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
