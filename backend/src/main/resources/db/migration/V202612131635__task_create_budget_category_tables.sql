-- SMW-107: default budget categories and each couple's own categories (see docs/design/task-model.md).
-- Must match modules/task/entity/BudgetCategoryTemplate.java and BudgetCategory.java (Hibernate validates it at startup).
CREATE TABLE budget_category_template (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    code          VARCHAR(40) NOT NULL,
    name          VARCHAR(60) NOT NULL,
    display_order INT         NOT NULL,
    created_at    DATETIME(6) NOT NULL,
    updated_at    DATETIME(6) NOT NULL,
    CONSTRAINT pk_budget_category_template PRIMARY KEY (id),
    -- Task templates point to the code, not the id
    CONSTRAINT uk_budget_category_template_code UNIQUE (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO budget_category_template (code, name, display_order, created_at, updated_at) VALUES
    ('VENUE',         'Venue & reception',           1,  NOW(6), NOW(6)),
    ('CEREMONY',      'Poruwa ceremony & astrology', 2,  NOW(6), NOW(6)),
    ('PHOTO_VIDEO',   'Photography & video',         3,  NOW(6), NOW(6)),
    ('FOOD',          'Catering & cake',             4,  NOW(6), NOW(6)),
    ('ATTIRE',        'Bridal dressing & attire',    5,  NOW(6), NOW(6)),
    ('DECOR',         'Decoration & flowers',        6,  NOW(6), NOW(6)),
    ('ENTERTAINMENT', 'Music & dancing',             7,  NOW(6), NOW(6)),
    ('STATIONERY',    'Invitations',                 8,  NOW(6), NOW(6)),
    ('TRANSPORT',     'Transport',                   9,  NOW(6), NOW(6)),
    ('JEWELLERY',     'Jewellery & rings',           10, NOW(6), NOW(6)),
    ('HOMECOMING',    'Homecoming',                  11, NOW(6), NOW(6)),
    ('HONEYMOON',     'Honeymoon',                   12, NOW(6), NOW(6)),
    ('OTHER',         'Other',                       13, NOW(6), NOW(6));

CREATE TABLE budget_category (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT         NOT NULL,
    name           VARCHAR(60)    NOT NULL,
    planned_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    display_order  INT            NOT NULL DEFAULT 0,
    created_at     DATETIME(6)    NOT NULL,
    updated_at     DATETIME(6)    NOT NULL,
    CONSTRAINT pk_budget_category PRIMARY KEY (id),
    -- The collation ignores case, so "Venue" and "venue" clash. Also serves the FK
    CONSTRAINT uk_budget_category_couple_name UNIQUE (couple_user_id, name),
    CONSTRAINT fk_budget_category_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_budget_category_planned CHECK (planned_amount >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
