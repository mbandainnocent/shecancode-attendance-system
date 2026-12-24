package com.shecancode.attendence.Attendence.dao;

import java.util.UUID;

public record SkippedStudent(UUID studentId, Reason reason) {

    public enum Reason {
        NOT_FOUND,
        NOT_IN_COHORT,
        // In the cohort, but in another group than the register's.
        NOT_IN_GROUP,
        // The date is before the student joined or after they left.
        NOT_ENROLLED,
        DROPPED_OUT,
        INACTIVE,
        GRADUATED
    }
}
