-- cms/V2: soft-delete partial unique slug indexes, optimistic-lock version columns,
-- and composite secondary indexes for public feeds / category filtering / author listings.
-- Idempotent across fresh and upgraded databases (handles legacy blog_* constraint names).
DO $$
DECLARE
    con_name TEXT;
BEGIN
    -- 1. Drop full-table UNIQUE constraints on cms_article.slug and cms_category.slug so soft-deleted slugs can be reused.
    FOR con_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
        WHERE t.relname = 'cms_article'
          AND c.contype = 'u'
          AND array_length(c.conkey, 1) = 1
          AND a.attname = 'slug'
    LOOP
        EXECUTE format('ALTER TABLE cms_article DROP CONSTRAINT %I', con_name);
    END LOOP;

    FOR con_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
        WHERE t.relname = 'cms_category'
          AND c.contype = 'u'
          AND array_length(c.conkey, 1) = 1
          AND a.attname = 'slug'
    LOOP
        EXECUTE format('ALTER TABLE cms_category DROP CONSTRAINT %I', con_name);
    END LOOP;
END $$;

-- 2. Partial unique indexes for active (non-deleted) slugs.
CREATE UNIQUE INDEX IF NOT EXISTS uq_cms_article_slug_active
    ON cms_article (slug)
    WHERE deleted = 0;

CREATE UNIQUE INDEX IF NOT EXISTS uq_cms_category_slug_active
    ON cms_category (slug)
    WHERE deleted = 0;

-- 3. Optimistic locking version columns.
ALTER TABLE cms_article
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE cms_category
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- 4. Secondary indexes eliminating sequential scans on public feeds, category filters, and author lists.
CREATE INDEX IF NOT EXISTS idx_cms_article_status_publish_active
    ON cms_article (status, publish_time DESC)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_cms_article_category_status_active
    ON cms_article (category_id, status)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_cms_article_author_create_active
    ON cms_article (author_id, create_time DESC)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_cms_category_status_sort_active
    ON cms_category (status, sort_order ASC)
    WHERE deleted = 0;
