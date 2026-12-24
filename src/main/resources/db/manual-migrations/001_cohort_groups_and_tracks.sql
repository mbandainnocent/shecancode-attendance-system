-- Cohort -> Groups -> Tracks, enrolment window, and per-group registers.
--
-- Run once against an existing database BEFORE deploying the version that needs it:
--   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f 001_cohort_groups_and_tracks.sql
-- Safe to re-run. Every existing cohort gets one "Default" group with one "General"
-- track (a cohort without groups), and every student, register and record is put in it.
BEGIN;

CREATE TABLE IF NOT EXISTS cohort_group (
    group_id   UUID PRIMARY KEY,
    cohort_id  UUID         NOT NULL REFERENCES cohort (cohort_id),
    name       VARCHAR(100) NOT NULL,
    sort_order INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uk_cohort_group_name UNIQUE (cohort_id, name)
);

CREATE TABLE IF NOT EXISTS cohort_track (
    track_id   UUID PRIMARY KEY,
    group_id   UUID         NOT NULL REFERENCES cohort_group (group_id),
    name       VARCHAR(100) NOT NULL,
    sort_order INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uk_cohort_track_name UNIQUE (group_id, name)
);

ALTER TABLE cohort
    ADD COLUMN IF NOT EXISTS has_groups       BOOLEAN    NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS stipend_currency VARCHAR(3) NOT NULL DEFAULT 'RWF';

INSERT INTO cohort_group (group_id, cohort_id, name, sort_order)
SELECT gen_random_uuid(), c.cohort_id, 'Default', 0
FROM cohort c
WHERE NOT EXISTS (SELECT 1 FROM cohort_group g WHERE g.cohort_id = c.cohort_id);

INSERT INTO cohort_track (track_id, group_id, name, sort_order)
SELECT gen_random_uuid(), g.group_id, 'General', 0
FROM cohort_group g
WHERE NOT EXISTS (SELECT 1 FROM cohort_track t WHERE t.group_id = g.group_id);

-- Students: group, track and enrolment window.
ALTER TABLE student
    ADD COLUMN IF NOT EXISTS group_id       UUID REFERENCES cohort_group (group_id),
    ADD COLUMN IF NOT EXISTS track_id       UUID REFERENCES cohort_track (track_id),
    ADD COLUMN IF NOT EXISTS enrolled_on    DATE,
    ADD COLUMN IF NOT EXISTS left_on        DATE,
    ADD COLUMN IF NOT EXISTS status_version INTEGER NOT NULL DEFAULT 0;

UPDATE student s
SET group_id = (SELECT g.group_id FROM cohort_group g
                WHERE g.cohort_id = s.cohort_id
                ORDER BY g.sort_order, g.name LIMIT 1)
WHERE s.group_id IS NULL;

UPDATE student s
SET track_id = (SELECT t.track_id FROM cohort_track t
                WHERE t.group_id = s.group_id
                ORDER BY t.sort_order, t.name LIMIT 1)
WHERE s.track_id IS NULL AND s.group_id IS NOT NULL;

-- Existing students are treated as enrolled from the cohort start.
UPDATE student s
SET enrolled_on = c.start_date
FROM cohort c
WHERE c.cohort_id = s.cohort_id AND s.enrolled_on IS NULL;

-- Dropped-out students had no drop date: use their last recorded day (or their enrolment
-- start when they have none). Check these and correct them by hand if needed.
UPDATE student s
SET left_on = COALESCE((SELECT MAX(a.attendance_recorded_date) FROM attendance a WHERE a.student_id = s.student_id),
                       s.enrolled_on)
WHERE s.student_status = 'DROPPED_OUT' AND s.left_on IS NULL;

-- Registers are per group per date.
ALTER TABLE attendance_session ADD COLUMN IF NOT EXISTS group_id UUID REFERENCES cohort_group (group_id);

UPDATE attendance_session s
SET group_id = (SELECT g.group_id FROM cohort_group g
                WHERE g.cohort_id = s.cohort_id
                ORDER BY g.sort_order, g.name LIMIT 1)
WHERE s.group_id IS NULL;

ALTER TABLE attendance_session ALTER COLUMN group_id SET NOT NULL;
ALTER TABLE attendance_session DROP CONSTRAINT IF EXISTS uk_session_cohort_date;
ALTER TABLE attendance_session DROP CONSTRAINT IF EXISTS uk_session_group_date;
ALTER TABLE attendance_session ADD CONSTRAINT uk_session_group_date UNIQUE (group_id, session_date);

-- Records keep the group they were taken in and the student's track on the day.
ALTER TABLE attendance
    ADD COLUMN IF NOT EXISTS group_id UUID REFERENCES cohort_group (group_id),
    ADD COLUMN IF NOT EXISTS track_id UUID REFERENCES cohort_track (track_id);

UPDATE attendance a
SET group_id = s.group_id
FROM attendance_session s
WHERE s.session_id = a.session_id AND a.group_id IS NULL;

UPDATE attendance a
SET track_id = st.track_id
FROM student st
WHERE st.student_id = a.student_id AND a.track_id IS NULL;

ALTER TABLE attendance ALTER COLUMN group_id SET NOT NULL;

-- Revision of each record, sent as the attendance event version (was always 1, so the
-- stipend service ignored every change after the first save).
ALTER TABLE attendance ADD COLUMN IF NOT EXISTS revision INTEGER NOT NULL DEFAULT 1;
CREATE INDEX IF NOT EXISTS idx_attendance_group_date ON attendance (group_id, attendance_recorded_date);

-- Hibernate may have created a CHECK constraint listing the old event types; the
-- outbox now also stores STUDENT_STATUS_CHANGED.
DO $$
DECLARE r RECORD;
BEGIN
    IF to_regclass('attendance_outbox') IS NOT NULL THEN
        FOR r IN SELECT conname FROM pg_constraint
                 WHERE conrelid = 'attendance_outbox'::regclass AND contype = 'c'
                   AND pg_get_constraintdef(oid) ILIKE '%event_type%'
        LOOP
            EXECUTE format('ALTER TABLE attendance_outbox DROP CONSTRAINT %I', r.conname);
        END LOOP;
    END IF;
END $$;

COMMIT;
