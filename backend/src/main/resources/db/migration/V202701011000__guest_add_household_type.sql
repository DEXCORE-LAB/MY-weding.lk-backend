-- SMW-159: a friend or other guest without a family is a household of one person with its own type, so
-- the invitation, RSVP link and answers work the same way. Existing rows are real households.
-- Must match modules/guest/entity/Household.java (Hibernate validates it at startup).
ALTER TABLE household
    ADD COLUMN type VARCHAR(10) NOT NULL DEFAULT 'HOUSEHOLD' AFTER name;
