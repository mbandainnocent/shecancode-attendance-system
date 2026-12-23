-- Changes for the December 2026 frontend report.
--
-- Run once against an existing database BEFORE deploying the version that needs it:
--   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f 002_frontend_report_2026_12.sql
-- Safe to re-run. ddl-auto=update also adds these columns (nullable where needed, and the code
-- copes with NULLs from before), so this script mainly backfills old rows and adds the index.
BEGIN;

-- 3.3 Register revisions: optimistic locking of attendance registers.
ALTER TABLE attendance_session ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- 4.1-4.3 Refresh-token families: reuse detection, logout, absolute session lifetime.
-- (refresh_token is created by Hibernate, not schema.sql, so it may not exist yet.)
DO $$
BEGIN
    IF to_regclass('refresh_token') IS NOT NULL THEN
        ALTER TABLE refresh_token ADD COLUMN IF NOT EXISTS family_id UUID;
        ALTER TABLE refresh_token ADD COLUMN IF NOT EXISTS session_started_at TIMESTAMP WITH TIME ZONE;
        UPDATE refresh_token SET family_id = id WHERE family_id IS NULL;
        UPDATE refresh_token SET session_started_at = created_at WHERE session_started_at IS NULL;
        CREATE INDEX IF NOT EXISTS idx_refresh_token_family ON refresh_token (family_id);
    END IF;
END $$;

-- 4.5 / 5.1 One-time tokens are bound to a purpose (activation or password reset).
ALTER TABLE activation_token ADD COLUMN IF NOT EXISTS purpose VARCHAR(32) DEFAULT 'ACTIVATION';
UPDATE activation_token SET purpose = 'ACTIVATION' WHERE purpose IS NULL;

-- 5.11 Account creation date (unknown, so NULL, for existing accounts).
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS created_at TIMESTAMP WITH TIME ZONE;

COMMIT;
