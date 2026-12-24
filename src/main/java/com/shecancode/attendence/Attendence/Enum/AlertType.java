package com.shecancode.attendence.Attendence.Enum;

public enum AlertType {
    // 3 absences in a row (ABSENT, ABSENT_COMMUNICATED or unmarked)
    CONSECUTIVE_ABSENCES,
    // 3 effective absences in total over the program (absences, unmarked days and every 3 lates)
    TOTAL_ABSENCES
}
