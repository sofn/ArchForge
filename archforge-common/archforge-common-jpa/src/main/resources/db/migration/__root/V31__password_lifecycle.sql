ALTER TABLE sys_user ADD COLUMN password_change_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE sys_user ADD COLUMN password_changed_at TIMESTAMP WITHOUT TIME ZONE;
UPDATE sys_user SET password_changed_at = CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
WHERE password_changed_at IS NULL;
-- Non-authenticating SHA-256 fingerprint of the immutable V2 initial bcrypt credential.
UPDATE sys_user SET password_change_required = TRUE
WHERE sha256(convert_to(password, 'UTF8')) = decode('2097991a8883970f659870bd22fde49b433dfaa8fb356ed82b6c10767d7b72f1', 'hex');
ALTER TABLE sys_user ALTER COLUMN password_change_required SET DEFAULT TRUE;
