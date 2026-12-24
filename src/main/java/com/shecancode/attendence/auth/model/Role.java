package com.shecancode.attendence.auth.model;

/**
 * RBAC roles:
 *  - ADMIN    : full access (manage users, cohorts, programs, students, attendance)
 *  - TRAINER  : can record / update attendance; read-only on students
 *  - STUDENT  : can view their own attendance records only
 *  - FINANCE  : invited by an ADMIN; read-only on programs, cohorts, students and
 *               attendance (cannot record attendance or add students). Calculates,
 *               approves and pays stipends in the stipend service.
 */
public enum Role {
    ADMIN,
    TRAINER,
    STUDENT,
    FINANCE
}
