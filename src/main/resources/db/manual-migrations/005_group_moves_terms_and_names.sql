-- Group moves, signed agreements and student names on accounts.
--
-- Run once against the attendance database AFTER deploying the version that needs it:
--   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f 005_group_moves_terms_and_names.sql
-- Then (stipend service already on its matching version, with its 009 migration run) call
--   POST /api/v1/admin/stipend-sync/students
-- so the stipend service learns about past moves, and recalculate any month not yet approved.
--
-- Safe to re-run: moves are only worked out for students who have none recorded.
BEGIN;

CREATE TABLE IF NOT EXISTS student_group_move (
    student_id UUID NOT NULL REFERENCES student (student_id),
    from_group_id UUID NOT NULL,
    moved_on DATE NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_student_group_move_student ON student_group_move (student_id);

CREATE TABLE IF NOT EXISTS terms_acceptance (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES student (student_id),
    version VARCHAR(50) NOT NULL,
    signed_name VARCHAR(150) NOT NULL,
    signed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_terms_acceptance_student_version UNIQUE (student_id, version)
);

-- 1. Moves made before they were recorded, worked out from the group on each attendance
--    record: the first day marked in the next group stands for the day of the move.
WITH marks AS (
    SELECT DISTINCT ON (student_id, attendance_recorded_date)
           student_id, attendance_recorded_date AS day, group_id
    FROM attendance
    ORDER BY student_id, attendance_recorded_date, updated_at DESC NULLS LAST
), steps AS (
    SELECT student_id, day, group_id,
           lag(group_id) OVER (PARTITION BY student_id ORDER BY day) AS before,
           row_number() OVER (PARTITION BY student_id ORDER BY day DESC) AS from_last
    FROM marks
), moves AS (
    SELECT student_id, before AS from_group_id, day AS moved_on
    FROM steps WHERE before IS NOT NULL AND before <> group_id
    UNION ALL
    -- Moved since their last mark: the new group's days count from the day after it.
    SELECT last.student_id, last.group_id, last.day
    FROM steps last JOIN student s ON s.student_id = last.student_id
    WHERE last.from_last = 1 AND s.group_id IS NOT NULL AND s.group_id <> last.group_id
)
INSERT INTO student_group_move (student_id, from_group_id, moved_on)
SELECT m.student_id, m.from_group_id, m.moved_on
FROM moves m
WHERE NOT EXISTS (SELECT 1 FROM student_group_move known WHERE known.student_id = m.student_id);

-- 2. A student's account carries their name, so the user list can show and search it.
UPDATE app_user u
SET full_name = trim(s.student_first_name || ' ' || s.student_last_name)
FROM student s
WHERE s.user_id = u.user_id
  AND u.full_name IS NULL
  AND s.student_first_name IS NOT NULL
  AND s.student_last_name IS NOT NULL;

COMMIT;
