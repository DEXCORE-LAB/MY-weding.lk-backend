-- SMW-60: the 16 vendor categories and the package fields each one needs (see docs/design/vendor-package-model.md).
-- Attributes find their category by code, so no ids are hard-coded.
INSERT INTO vendor_category (code, name, description, display_order, active, created_at, updated_at) VALUES
    ('RECEPTION_HALL',     'Reception Hall',     'Hotels and halls for the wedding reception',         1,  TRUE, NOW(6), NOW(6)),
    ('PHOTOGRAPHER',       'Photographer',       'Wedding day, pre-shoot and album photography',        2,  TRUE, NOW(6), NOW(6)),
    ('VIDEOGRAPHER',       'Videographer',       'Wedding films, highlights and drone shots',           3,  TRUE, NOW(6), NOW(6)),
    ('DECORATOR',          'Decorator',          'Hall, poruwa and table decorations',                  4,  TRUE, NOW(6), NOW(6)),
    ('FLORIST',            'Florist',            'Bouquets and fresh flower arrangements',              5,  TRUE, NOW(6), NOW(6)),
    ('CATERER',            'Caterer',            'Food and drinks for the wedding guests',              6,  TRUE, NOW(6), NOW(6)),
    ('BRIDAL_DRESSING',    'Bridal Dressing',    'Bridal dressing, makeup and hair',                    7,  TRUE, NOW(6), NOW(6)),
    ('GROOM_WEAR',         'Groom Wear',         'Outfits for the groom and groomsmen',                 8,  TRUE, NOW(6), NOW(6)),
    ('WEDDING_CAKE',       'Wedding Cake',       'Wedding cakes and cake structures',                   9,  TRUE, NOW(6), NOW(6)),
    ('MUSIC_DJ_BAND',      'Music / DJ / Band',  'Live bands, DJs and sound systems',                   10, TRUE, NOW(6), NOW(6)),
    ('DANCING_TROUPE',     'Dancing Troupe',     'Traditional and modern dance performances',           11, TRUE, NOW(6), NOW(6)),
    ('TRANSPORT',          'Transport',          'Wedding cars and guest transport',                    12, TRUE, NOW(6), NOW(6)),
    ('INVITATION_CARDS',   'Invitation Cards',   'Designed and printed wedding invitations',            13, TRUE, NOW(6), NOW(6)),
    ('PORUWA_CEREMONY',    'Poruwa Ceremony',    'Poruwa structure, ashtaka and ceremony items',        14, TRUE, NOW(6), NOW(6)),
    ('JEWELLERY',          'Jewellery',          'Bridal jewellery to buy or rent',                     15, TRUE, NOW(6), NOW(6)),
    ('WEDDING_ASTROLOGER', 'Wedding Astrologer', 'Horoscope matching and auspicious times (nakath)',    16, TRUE, NOW(6), NOW(6));

INSERT INTO category_attribute (category_id, attr_key, label, data_type, unit, required, display_order, created_at, updated_at)
SELECT c.id, a.attr_key, a.label, a.data_type, a.unit, a.required, a.display_order, NOW(6), NOW(6)
FROM vendor_category c
JOIN (
    SELECT 'RECEPTION_HALL' AS code, 'max_guests' AS attr_key, 'Maximum guests' AS label, 'INTEGER' AS data_type, 'guests' AS unit, TRUE AS required, 1 AS display_order
    UNION ALL SELECT 'RECEPTION_HALL',     'table_count',                 'Number of tables',             'INTEGER', 'tables',  TRUE,  2
    UNION ALL SELECT 'RECEPTION_HALL',     'chair_count',                 'Number of chairs',             'INTEGER', 'chairs',  TRUE,  3
    UNION ALL SELECT 'RECEPTION_HALL',     'menu_included',               'Menu included',                'BOOLEAN', NULL,      FALSE, 4

    UNION ALL SELECT 'PHOTOGRAPHER',       'coverage_hours',              'Coverage',                     'INTEGER', 'hours',   TRUE,  1
    UNION ALL SELECT 'PHOTOGRAPHER',       'photo_count',                 'Edited photos',                'INTEGER', 'photos',  FALSE, 2
    UNION ALL SELECT 'PHOTOGRAPHER',       'album_included',              'Album included',               'BOOLEAN', NULL,      FALSE, 3
    UNION ALL SELECT 'PHOTOGRAPHER',       'pre_shoot_included',          'Pre-shoot included',           'BOOLEAN', NULL,      FALSE, 4

    UNION ALL SELECT 'VIDEOGRAPHER',       'coverage_hours',              'Coverage',                     'INTEGER', 'hours',   TRUE,  1
    UNION ALL SELECT 'VIDEOGRAPHER',       'video_minutes',               'Final video length',           'INTEGER', 'minutes', FALSE, 2
    UNION ALL SELECT 'VIDEOGRAPHER',       'drone_included',              'Drone included',               'BOOLEAN', NULL,      FALSE, 3

    UNION ALL SELECT 'DECORATOR',          'theme',                       'Theme',                        'TEXT',    NULL,      TRUE,  1
    UNION ALL SELECT 'DECORATOR',          'setup_hours',                 'Setup time',                   'INTEGER', 'hours',   FALSE, 2
    UNION ALL SELECT 'DECORATOR',          'poruwa_decoration_included',  'Poruwa decoration included',   'BOOLEAN', NULL,      FALSE, 3
    UNION ALL SELECT 'DECORATOR',          'table_centerpieces',          'Table centerpieces',           'INTEGER', NULL,      FALSE, 4

    UNION ALL SELECT 'FLORIST',            'bouquet_count',               'Bouquets',                     'INTEGER', NULL,      TRUE,  1
    UNION ALL SELECT 'FLORIST',            'flower_type',                 'Flower type',                  'TEXT',    NULL,      FALSE, 2
    UNION ALL SELECT 'FLORIST',            'hall_flowers_included',       'Hall flowers included',        'BOOLEAN', NULL,      FALSE, 3

    UNION ALL SELECT 'CATERER',            'plates_included',             'Plates included',              'INTEGER', 'plates',  TRUE,  1
    UNION ALL SELECT 'CATERER',            'menu_items',                  'Menu items',                   'TEXT',    NULL,      FALSE, 2

    UNION ALL SELECT 'BRIDAL_DRESSING',    'dressing_style',              'Dressing style',               'TEXT',    NULL,      TRUE,  1
    UNION ALL SELECT 'BRIDAL_DRESSING',    'bridesmaids_included',        'Bridesmaids dressed',          'INTEGER', 'people',  FALSE, 2
    UNION ALL SELECT 'BRIDAL_DRESSING',    'makeup_trial_included',       'Makeup trial included',        'BOOLEAN', NULL,      FALSE, 3
    UNION ALL SELECT 'BRIDAL_DRESSING',    'going_away_dressing_included','Going-away dressing included', 'BOOLEAN', NULL,      FALSE, 4

    UNION ALL SELECT 'GROOM_WEAR',         'outfit_type',                 'Outfit type',                  'TEXT',    NULL,      TRUE,  1
    UNION ALL SELECT 'GROOM_WEAR',         'groomsmen_included',          'Groomsmen outfits',            'INTEGER', 'people',  FALSE, 2
    UNION ALL SELECT 'GROOM_WEAR',         'rental',                      'Rental',                       'BOOLEAN', NULL,      FALSE, 3

    UNION ALL SELECT 'WEDDING_CAKE',       'weight',                      'Cake weight',                  'DECIMAL', 'kg',      TRUE,  1
    UNION ALL SELECT 'WEDDING_CAKE',       'tiers',                       'Tiers',                        'INTEGER', NULL,      FALSE, 2
    UNION ALL SELECT 'WEDDING_CAKE',       'flavour',                     'Flavour',                      'TEXT',    NULL,      FALSE, 3
    UNION ALL SELECT 'WEDDING_CAKE',       'cake_structure_included',     'Cake structure included',      'BOOLEAN', NULL,      FALSE, 4

    UNION ALL SELECT 'MUSIC_DJ_BAND',      'performance_hours',           'Performance time',             'INTEGER', 'hours',   TRUE,  1
    UNION ALL SELECT 'MUSIC_DJ_BAND',      'band_members',                'Band members',                 'INTEGER', 'people',  FALSE, 2
    UNION ALL SELECT 'MUSIC_DJ_BAND',      'sound_system_included',       'Sound system included',        'BOOLEAN', NULL,      FALSE, 3

    UNION ALL SELECT 'DANCING_TROUPE',     'dancer_count',                'Dancers',                      'INTEGER', 'people',  TRUE,  1
    UNION ALL SELECT 'DANCING_TROUPE',     'performance_minutes',         'Performance time',             'INTEGER', 'minutes', FALSE, 2
    UNION ALL SELECT 'DANCING_TROUPE',     'dance_style',                 'Dance style',                  'TEXT',    NULL,      FALSE, 3

    UNION ALL SELECT 'TRANSPORT',          'vehicle_type',                'Vehicle type',                 'TEXT',    NULL,      TRUE,  1
    UNION ALL SELECT 'TRANSPORT',          'vehicle_count',               'Vehicles',                     'INTEGER', NULL,      FALSE, 2
    UNION ALL SELECT 'TRANSPORT',          'hours_included',              'Hours included',               'INTEGER', 'hours',   FALSE, 3
    UNION ALL SELECT 'TRANSPORT',          'decoration_included',         'Decoration included',          'BOOLEAN', NULL,      FALSE, 4

    UNION ALL SELECT 'INVITATION_CARDS',   'card_count',                  'Cards',                        'INTEGER', 'cards',   TRUE,  1
    UNION ALL SELECT 'INVITATION_CARDS',   'printing_type',               'Printing type',                'TEXT',    NULL,      FALSE, 2
    UNION ALL SELECT 'INVITATION_CARDS',   'envelopes_included',          'Envelopes included',           'BOOLEAN', NULL,      FALSE, 3

    UNION ALL SELECT 'PORUWA_CEREMONY',    'poruwa_structure_included',   'Poruwa structure included',    'BOOLEAN', NULL,      TRUE,  1
    UNION ALL SELECT 'PORUWA_CEREMONY',    'ashtaka_reciter_included',    'Ashtaka reciter included',     'BOOLEAN', NULL,      FALSE, 2
    UNION ALL SELECT 'PORUWA_CEREMONY',    'jayamangala_singers',         'Jayamangala gatha singers',    'INTEGER', 'people',  FALSE, 3

    UNION ALL SELECT 'JEWELLERY',          'metal_type',                  'Metal type',                   'TEXT',    NULL,      TRUE,  1
    UNION ALL SELECT 'JEWELLERY',          'set_pieces',                  'Pieces in the set',            'INTEGER', 'pieces',  FALSE, 2
    UNION ALL SELECT 'JEWELLERY',          'rental',                      'Rental',                       'BOOLEAN', NULL,      FALSE, 3

    UNION ALL SELECT 'WEDDING_ASTROLOGER', 'horoscope_matching',          'Horoscope matching',           'BOOLEAN', NULL,      FALSE, 1
    UNION ALL SELECT 'WEDDING_ASTROLOGER', 'auspicious_times',            'Auspicious times (nakath)',    'BOOLEAN', NULL,      FALSE, 2
    UNION ALL SELECT 'WEDDING_ASTROLOGER', 'consultation_mode',           'Consultation mode',            'TEXT',    NULL,      FALSE, 3
) a ON a.code = c.code;
