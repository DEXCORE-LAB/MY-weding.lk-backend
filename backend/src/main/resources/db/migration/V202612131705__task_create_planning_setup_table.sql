-- SMW-107: one row = this couple's default tasks and budget categories were created (see docs/design/task-model.md).
-- Must match modules/task/entity/CouplePlanningSetup.java (Hibernate validates it at startup).
CREATE TABLE couple_planning_setup (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT      NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_couple_planning_setup PRIMARY KEY (id),
    -- Two requests at once: the second insert fails here, so defaults are created only once
    CONSTRAINT uk_couple_planning_setup_couple UNIQUE (couple_user_id),
    CONSTRAINT fk_couple_planning_setup_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
