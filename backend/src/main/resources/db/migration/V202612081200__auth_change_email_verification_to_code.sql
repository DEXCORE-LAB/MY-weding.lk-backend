-- SMW-89: email verification uses a 6-digit code instead of a link.
-- Must match modules/auth/entity/EmailVerificationToken.java (Hibernate validates it at startup).
-- code_hash = HMAC-SHA256 (with a server secret) of the user id and the code, never the code itself.
-- attempts = how many tries were made on this code; at the max the code is locked.

-- Old link tokens are useless now. Unverified users just ask for a new code.
-- Only this table changes: users (and the seeded, already verified accounts) are untouched.
DELETE FROM email_verification_token;

-- Codes can repeat (only 1M values), so the hash is no longer unique.
ALTER TABLE email_verification_token
    DROP INDEX uk_email_verification_token_token_hash,
    RENAME COLUMN token_hash TO code_hash,
    ADD COLUMN attempts INT NOT NULL DEFAULT 0 AFTER code_hash;
