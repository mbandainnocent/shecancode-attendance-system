-- Clean-up for students and cohorts deleted before deletions reached the stipend service
-- and before deleting resolved absence alerts.
--
-- Run once against the attendance database AFTER deploying the version that needs it:
--   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f 004_deleted_students_and_alerts.sql
-- Then (stipend service already on its matching version, with its 008 migration run) call
--   POST /api/v1/admin/stipend-sync/students
-- which now also sends every deleted student to the stipend service, so their unapproved
-- stipends are cancelled there.
--
-- Not safe to re-run as a whole: step 1 bumps the status version again. Re-running only
-- step 2 is harmless.
BEGIN;

-- 1. Deleted students: one status-version step for the deletion (what deleting now does),
--    so the stipend service accepts the DELETED event sent by the resync above.
UPDATE student
SET status_version = status_version + 1
WHERE deleted_at IS NOT NULL;

-- 2. Absence alerts of deleted students or deleted cohorts are no longer active.
UPDATE attendance_alert alert
SET status      = 'RESOLVED',
    resolved_at = now()
WHERE alert.status = 'ACTIVE'
  AND (EXISTS (SELECT 1 FROM student s WHERE s.student_id = alert.student_id AND s.deleted_at IS NOT NULL)
    OR EXISTS (SELECT 1 FROM cohort c WHERE c.cohort_id = alert.cohort_id AND c.deleted_at IS NOT NULL));

COMMIT;
