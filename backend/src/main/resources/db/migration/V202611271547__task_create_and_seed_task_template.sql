-- SMW-65: default tasks copied into a couple's task list (see docs/design/task-model.md).
-- Must match modules/task/entity/TaskTemplate.java (Hibernate validates it at startup).
CREATE TABLE task_template (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    title              VARCHAR(120) NOT NULL,
    vendor_category_id BIGINT       NULL,
    display_order      INT          NOT NULL,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    CONSTRAINT pk_task_template PRIMARY KEY (id),
    CONSTRAINT fk_task_template_category FOREIGN KEY (vendor_category_id) REFERENCES vendor_category (id) ON DELETE RESTRICT,
    INDEX idx_task_template_category (vendor_category_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- One vendor task per category, found by code so no ids are hard-coded
INSERT INTO task_template (title, vendor_category_id, display_order, created_at, updated_at)
SELECT t.title, c.id, t.display_order, NOW(6), NOW(6)
FROM vendor_category c
JOIN (
    SELECT 'RECEPTION_HALL' AS code, 'Book a reception hall' AS title, 1 AS display_order
    UNION ALL SELECT 'PHOTOGRAPHER',       'Book a photographer',          2
    UNION ALL SELECT 'VIDEOGRAPHER',       'Book a videographer',          3
    UNION ALL SELECT 'DECORATOR',          'Book a decorator',             4
    UNION ALL SELECT 'FLORIST',            'Book a florist',               5
    UNION ALL SELECT 'CATERER',            'Book a caterer',               6
    UNION ALL SELECT 'BRIDAL_DRESSING',    'Book bridal dressing',         7
    UNION ALL SELECT 'GROOM_WEAR',         'Book groom wear',              8
    UNION ALL SELECT 'WEDDING_CAKE',       'Order the wedding cake',       9
    UNION ALL SELECT 'MUSIC_DJ_BAND',      'Book music, DJ or a band',     10
    UNION ALL SELECT 'DANCING_TROUPE',     'Book a dancing troupe',        11
    UNION ALL SELECT 'TRANSPORT',          'Book wedding transport',       12
    UNION ALL SELECT 'INVITATION_CARDS',   'Order invitation cards',       13
    UNION ALL SELECT 'PORUWA_CEREMONY',    'Book the poruwa ceremony',     14
    UNION ALL SELECT 'JEWELLERY',          'Choose bridal jewellery',      15
    UNION ALL SELECT 'WEDDING_ASTROLOGER', 'Consult a wedding astrologer', 16
) t ON t.code = c.code;

-- Tasks that don't need a vendor
INSERT INTO task_template (title, vendor_category_id, display_order, created_at, updated_at) VALUES
    ('Prepare the guest list',     NULL, 17, NOW(6), NOW(6)),
    ('Choose the wedding outfits', NULL, 18, NOW(6), NOW(6)),
    ('Buy the rings',              NULL, 19, NOW(6), NOW(6)),
    ('Send invitations',           NULL, 20, NOW(6), NOW(6)),
    ('Plan the table seating',     NULL, 21, NOW(6), NOW(6)),
    ('Register the marriage',      NULL, 22, NOW(6), NOW(6)),
    ('Plan the honeymoon',         NULL, 23, NOW(6), NOW(6));
