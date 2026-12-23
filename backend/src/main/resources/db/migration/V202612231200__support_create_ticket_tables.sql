-- SMW-138: support tickets from couples and vendors, and the messages in them.
-- Must match modules/support/entity/SupportTicket.java and SupportMessage.java (Hibernate validates them at startup).
CREATE TABLE support_ticket (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    -- The couple or vendor who opened it
    user_id    BIGINT       NOT NULL,
    category   VARCHAR(20)  NOT NULL,
    subject    VARCHAR(120) NOT NULL,
    status     VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    CONSTRAINT pk_support_ticket PRIMARY KEY (id),
    CONSTRAINT fk_support_ticket_user FOREIGN KEY (user_id) REFERENCES users (id),
    INDEX idx_support_ticket_user (user_id, updated_at),
    INDEX idx_support_ticket_status (status, updated_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE support_message (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    ticket_id  BIGINT        NOT NULL,
    -- The ticket's user or an admin
    sender_id  BIGINT        NOT NULL,
    message    VARCHAR(2000) NOT NULL,
    created_at DATETIME(6)   NOT NULL,
    updated_at DATETIME(6)   NOT NULL,
    CONSTRAINT pk_support_message PRIMARY KEY (id),
    CONSTRAINT fk_support_message_ticket FOREIGN KEY (ticket_id) REFERENCES support_ticket (id) ON DELETE CASCADE,
    CONSTRAINT fk_support_message_sender FOREIGN KEY (sender_id) REFERENCES users (id),
    INDEX idx_support_message_ticket (ticket_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
