-- SMW-107: money a couple spent on things that aren't on a vendor task (see docs/design/task-model.md).
-- Must match modules/task/entity/Expense.java (Hibernate validates it at startup).
CREATE TABLE expense (
    id                 BIGINT         NOT NULL AUTO_INCREMENT,
    couple_user_id     BIGINT         NOT NULL,
    budget_category_id BIGINT         NOT NULL,
    title              VARCHAR(120)   NOT NULL,
    amount             DECIMAL(12, 2) NOT NULL,
    paid_on            DATE           NULL,
    note               VARCHAR(500)   NULL,
    created_at         DATETIME(6)    NOT NULL,
    updated_at         DATETIME(6)    NOT NULL,
    CONSTRAINT pk_expense PRIMARY KEY (id),
    CONSTRAINT fk_expense_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE,
    -- The service refuses to delete a category with expenses (CATEGORY_HAS_EXPENSES).
    -- CASCADE, not RESTRICT, so deleting a user is never blocked
    CONSTRAINT fk_expense_category FOREIGN KEY (budget_category_id) REFERENCES budget_category (id) ON DELETE CASCADE,
    CONSTRAINT chk_expense_amount CHECK (amount > 0),
    -- The couple's expenses, newest first. Also serves the couple FK
    INDEX idx_expense_couple_paid (couple_user_id, paid_on),
    INDEX idx_expense_category (budget_category_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
