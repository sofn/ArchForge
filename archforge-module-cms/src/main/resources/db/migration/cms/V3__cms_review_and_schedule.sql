-- cms/V3: reviewers can send a draft back with a reason, and a draft can publish itself at a set time.
ALTER TABLE cms_article ADD COLUMN IF NOT EXISTS reject_reason VARCHAR(500);
ALTER TABLE cms_article ADD COLUMN IF NOT EXISTS scheduled_publish_time TIMESTAMP;

-- The job that publishes due drafts, every five minutes (limits sys_job_log growth until log retention exists).
-- sys_scheduled_job belongs to the user module; skip when it is not installed. The job runs only where its bean
-- is allow-listed (arch-forge.scheduler.allowed-job-beans).
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = 'public' AND table_name = 'sys_scheduled_job'
    ) THEN
        INSERT INTO sys_scheduled_job
            (job_name, job_group, description, bean_name, method_name, method_params, cron, misfire_policy, concurrent,
             status, deleted, create_time, update_time)
        VALUES
            ('cms-publish-due', 'DEFAULT', 'CMS: publish drafts whose scheduled time has come',
             'cmsScheduledPublishJob', 'publishDue', NULL, '0 */5 * * * *', 1, 0, 0, 0, NOW(), NOW())
        ON CONFLICT (job_name, job_group) DO NOTHING;
    END IF;
END $$;
