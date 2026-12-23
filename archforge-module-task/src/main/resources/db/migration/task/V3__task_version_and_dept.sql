-- task/V3: optimistic-lock version, and the owner's department for data scope.
ALTER TABLE task ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE task ADD COLUMN IF NOT EXISTS dept_id BIGINT;

-- Existing rows take their owner's department. sys_user belongs to the user module; skip when it is not installed.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = 'public' AND table_name = 'sys_user'
    ) THEN
        UPDATE task t
        SET dept_id = u.dept_id
        FROM sys_user u
        WHERE t.dept_id IS NULL AND u.user_id = t.uid;
    END IF;
END $$;
