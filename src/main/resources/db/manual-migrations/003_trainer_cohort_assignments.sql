-- Trainer cohort access assignments. Safe to run more than once.
CREATE TABLE IF NOT EXISTS trainer_cohort_assignments (
    id UUID PRIMARY KEY,
    trainer_id UUID NOT NULL REFERENCES app_user (user_id),
    cohort_id UUID NOT NULL REFERENCES cohort (cohort_id),
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uk_trainer_cohort_assignment UNIQUE (trainer_id, cohort_id)
);
