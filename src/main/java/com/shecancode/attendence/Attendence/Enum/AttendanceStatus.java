package com.shecancode.attendence.Attendence.Enum;

public enum AttendanceStatus {
    PRESENT, ABSENT, ABSENT_COMMUNICATED, LATE_PRESENT;

    public boolean isAbsence() {
        return this == ABSENT || this == ABSENT_COMMUNICATED;
    }

    /** Statuses that may carry an arrival time (optional). Absences never have one. */
    public boolean allowsCheckInTime() {
        return this == PRESENT || this == LATE_PRESENT;
    }
}
