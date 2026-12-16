-- A login name and an e-mail address identify one account: the finders expect one row, and two rows lock both
-- accounts out. Existing duplicates are not repaired here — the migration stops and names them.
DO $$
DECLARE
    dup text;
BEGIN
    SELECT string_agg(username, ', ') INTO dup
    FROM (SELECT username FROM sys_user GROUP BY username HAVING count(*) > 1) d;
    IF dup IS NOT NULL THEN
        RAISE EXCEPTION 'sys_user has duplicate usernames: %. Resolve them, then migrate again.', dup;
    END IF;

    SELECT string_agg(email, ', ') INTO dup
    FROM (SELECT email FROM sys_user WHERE email <> '' GROUP BY email HAVING count(*) > 1) d;
    IF dup IS NOT NULL THEN
        RAISE EXCEPTION 'sys_user has duplicate e-mail addresses: %. Resolve them, then migrate again.', dup;
    END IF;
END $$;

-- Soft-deleted rows count too: the finders read them as well.
CREATE UNIQUE INDEX IF NOT EXISTS uq_sys_user_username ON sys_user (username);
CREATE UNIQUE INDEX IF NOT EXISTS uq_sys_user_email ON sys_user (email) WHERE email <> '';
