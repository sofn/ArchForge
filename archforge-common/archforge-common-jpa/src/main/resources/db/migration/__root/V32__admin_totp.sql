CREATE TABLE sys_user_totp (
    user_id BIGINT PRIMARY KEY REFERENCES sys_user(user_id) ON DELETE CASCADE,
    encrypted_secret TEXT NOT NULL,
    security_version VARCHAR(32) NOT NULL,
    last_accepted_step BIGINT NOT NULL
);
CREATE TABLE sys_user_totp_recovery (
    user_id BIGINT NOT NULL REFERENCES sys_user_totp(user_id) ON DELETE CASCADE,
    code_hash VARCHAR(64) NOT NULL,
    PRIMARY KEY (user_id, code_hash)
);
