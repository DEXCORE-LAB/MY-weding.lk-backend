-- SMW-74: messages from the public contact form.
-- Must match modules/contact/entity/ContactMessage.java (Hibernate validates it at startup).
-- No user_id: the form is public and we never trust ids from the client.
CREATE TABLE contact_message (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    name       VARCHAR(100)  NOT NULL,
    email      VARCHAR(255)  NOT NULL,
    subject    VARCHAR(150)  NOT NULL,
    message    VARCHAR(2000) NOT NULL,
    created_at DATETIME(6)   NOT NULL,
    updated_at DATETIME(6)   NOT NULL,
    CONSTRAINT pk_contact_message PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
