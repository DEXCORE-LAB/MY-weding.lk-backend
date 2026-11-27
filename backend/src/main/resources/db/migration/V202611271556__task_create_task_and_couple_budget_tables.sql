-- SMW-65: a couple's planning tasks and their total budget (see docs/design/task-model.md).
-- Must match modules/task/entity/Task.java and CoupleBudget.java (Hibernate validates it at startup).
CREATE TABLE task (
    id                         BIGINT         NOT NULL AUTO_INCREMENT,
    couple_user_id             BIGINT         NOT NULL,
    title                      VARCHAR(120)   NOT NULL,
    vendor_category_id         BIGINT         NULL,
    status                     VARCHAR(20)    NOT NULL DEFAULT 'NO_VENDOR',
    selected_vendor_package_id BIGINT         NULL,
    selected_price             DECIMAL(12, 2) NULL,
    external_vendor_name       VARCHAR(120)   NULL,
    external_vendor_contact    VARCHAR(120)   NULL,
    external_price             DECIMAL(12, 2) NULL,
    estimated_cost             DECIMAL(12, 2) NULL,
    due_date                   DATE           NULL,
    display_order              INT            NOT NULL DEFAULT 0,
    is_default                 BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at                 DATETIME(6)    NOT NULL,
    updated_at                 DATETIME(6)    NOT NULL,
    CONSTRAINT pk_task PRIMARY KEY (id),
    CONSTRAINT fk_task_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_category FOREIGN KEY (vendor_category_id) REFERENCES vendor_category (id) ON DELETE RESTRICT,
    CONSTRAINT fk_task_package FOREIGN KEY (selected_vendor_package_id) REFERENCES vendor_package (id) ON DELETE RESTRICT,
    -- No check uses an FK column (MySQL forbids that with ON DELETE actions)
    CONSTRAINT chk_task_selected_price CHECK (selected_price IS NULL OR selected_price >= 0),
    CONSTRAINT chk_task_estimated_cost CHECK (estimated_cost IS NULL OR estimated_cost >= 0),
    CONSTRAINT chk_task_external_price CHECK (external_price IS NULL OR external_price >= 0),
    -- External vendor needs a name, COMPLETED may keep it, every other status has none
    CONSTRAINT chk_task_external CHECK (
        (status = 'EXTERNAL_VENDOR' AND external_vendor_name IS NOT NULL)
        OR status = 'COMPLETED'
        OR (status NOT IN ('EXTERNAL_VENDOR', 'COMPLETED')
            AND external_vendor_name IS NULL
            AND external_vendor_contact IS NULL
            AND external_price IS NULL)
    ),
    -- Also serves the couple_user_id FK
    INDEX idx_task_couple_order (couple_user_id, display_order),
    INDEX idx_task_category (vendor_category_id),
    INDEX idx_task_package (selected_vendor_package_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- No row means the couple hasn't set a budget yet
CREATE TABLE couple_budget (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT         NOT NULL,
    total_budget   DECIMAL(12, 2) NOT NULL,
    created_at     DATETIME(6)    NOT NULL,
    updated_at     DATETIME(6)    NOT NULL,
    CONSTRAINT pk_couple_budget PRIMARY KEY (id),
    -- One budget per couple, also serves the FK
    CONSTRAINT uk_couple_budget_couple UNIQUE (couple_user_id),
    CONSTRAINT fk_couple_budget_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_couple_budget_total CHECK (total_budget >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
