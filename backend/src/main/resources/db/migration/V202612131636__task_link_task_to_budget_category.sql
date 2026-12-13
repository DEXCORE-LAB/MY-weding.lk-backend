-- SMW-107: tasks count in a budget category, templates say which default category (see docs/design/task-model.md).
-- Must match modules/task/entity/Task.java and TaskTemplate.java (Hibernate validates it at startup).
ALTER TABLE task
    ADD COLUMN budget_category_id BIGINT NULL AFTER vendor_category_id,
    -- A deleted category leaves its tasks uncategorised
    ADD CONSTRAINT fk_task_budget_category FOREIGN KEY (budget_category_id) REFERENCES budget_category (id) ON DELETE SET NULL,
    ADD INDEX idx_task_budget_category (budget_category_id);

ALTER TABLE task_template
    ADD COLUMN budget_category_code VARCHAR(40) NULL AFTER vendor_category_id,
    ADD CONSTRAINT fk_task_template_budget_category FOREIGN KEY (budget_category_code) REFERENCES budget_category_template (code) ON DELETE RESTRICT,
    ADD INDEX idx_task_template_budget_category (budget_category_code);

-- Vendor tasks, found by their vendor category code
UPDATE task_template t
JOIN vendor_category c ON c.id = t.vendor_category_id
JOIN (
    SELECT 'RECEPTION_HALL' AS code, 'VENUE' AS budget_code
    UNION ALL SELECT 'PHOTOGRAPHER',       'PHOTO_VIDEO'
    UNION ALL SELECT 'VIDEOGRAPHER',       'PHOTO_VIDEO'
    UNION ALL SELECT 'DECORATOR',          'DECOR'
    UNION ALL SELECT 'FLORIST',            'DECOR'
    UNION ALL SELECT 'CATERER',            'FOOD'
    UNION ALL SELECT 'BRIDAL_DRESSING',    'ATTIRE'
    UNION ALL SELECT 'GROOM_WEAR',         'ATTIRE'
    UNION ALL SELECT 'WEDDING_CAKE',       'FOOD'
    UNION ALL SELECT 'MUSIC_DJ_BAND',      'ENTERTAINMENT'
    UNION ALL SELECT 'DANCING_TROUPE',     'ENTERTAINMENT'
    UNION ALL SELECT 'TRANSPORT',          'TRANSPORT'
    UNION ALL SELECT 'INVITATION_CARDS',   'STATIONERY'
    UNION ALL SELECT 'PORUWA_CEREMONY',    'CEREMONY'
    UNION ALL SELECT 'JEWELLERY',          'JEWELLERY'
    UNION ALL SELECT 'WEDDING_ASTROLOGER', 'CEREMONY'
) m ON m.code = c.code
SET t.budget_category_code = m.budget_code;

-- Tasks without a vendor, found by their seeded title. Guest list and seating have no cost, so they stay NULL
UPDATE task_template t
JOIN (
    SELECT 'Choose the wedding outfits' AS title, 'ATTIRE' AS budget_code
    UNION ALL SELECT 'Buy the rings',         'JEWELLERY'
    UNION ALL SELECT 'Send invitations',      'STATIONERY'
    UNION ALL SELECT 'Register the marriage', 'OTHER'
    UNION ALL SELECT 'Plan the honeymoon',    'HONEYMOON'
) m ON m.title = t.title
SET t.budget_category_code = m.budget_code
WHERE t.vendor_category_id IS NULL;

-- Two new templates approved by LP (13 Dec)
INSERT INTO task_template (title, vendor_category_id, budget_category_code, display_order, created_at, updated_at) VALUES
    ('Plan the homecoming',                 NULL, 'HOMECOMING', 24, NOW(6), NOW(6)),
    ('Order wedding cake boxes for guests', NULL, 'FOOD',       25, NOW(6), NOW(6));
