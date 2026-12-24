package com.shecancode.attendence.Attendence.Mapper;

import com.shecancode.attendence.Attendence.Model.Attendance;
import com.shecancode.attendence.Attendence.Model.AttendanceAlert;
import com.shecancode.attendence.Attendence.Model.AttendanceSession;
import com.shecancode.attendence.Attendence.dao.AttendanceAlertResponse;
import com.shecancode.attendence.Attendence.dao.AttendanceResponse;
import com.shecancode.attendence.Attendence.dao.StudentAttendanceRequestDto;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.Student;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

public class AttendanceMapper {

    public static Attendance toAttendance(StudentAttendanceRequestDto studentDto,
                                          Student student,
                                          AttendanceSession session,
                                          AppUser recorder) {
        Attendance attendance = Attendance.builder()
                .session(session)
                .student(student)
                .program(session.getProgram())
                .cohort(session.getCohort())
                .group(session.getGroup())
                .track(student.getTrack())
                .attendanceRecordedDate(session.getSessionDate())
                .build();
        applyEntry(attendance, studentDto, recorder);
        return attendance;
    }

    /** Copies the editable fields of an entry onto a (new or existing) attendance row. */
    public static void applyEntry(Attendance attendance, StudentAttendanceRequestDto dto, AppUser recorder) {
        attendance.setAttendanceStatus(dto.getAttendanceStatus());
        // Absent students have no check-in time; present/late may have one (optional).
        attendance.setCheckInTime(dto.getAttendanceStatus().allowsCheckInTime() ? dto.getCheckInTime() : null);
        attendance.setRemarks(dto.getRemarks());
        attendance.setRecordedById(recorder.getId());
        attendance.setRecordedByName(displayName(recorder));
    }

    /**
     * Created/updated times are stored as server-local wall-clock values (LocalDateTime.now()), so they
     * are read in the server's zone and sent with an explicit offset in the programme's zone. Sending
     * them bare made a server running in UTC show 21:41 for a register changed at 23:41 Kigali time.
     */
    static OffsetDateTime toBusinessTime(LocalDateTime serverLocal, ZoneId businessZone) {
        return serverLocal == null ? null
                : serverLocal.atZone(ZoneId.systemDefault()).withZoneSameInstant(businessZone).toOffsetDateTime();
    }

    public static AttendanceResponse toResponseDTO(Attendance attendance, LocalDate today, ZoneId businessZone) {
        Cohort cohort = attendance.getCohort();
        LocalDate graduationDate = cohort.getEndDate();

        return AttendanceResponse.builder()
                .attendanceId(attendance.getAttendanceId())
                .sessionId(attendance.getSession().getId())
                .studentId(attendance.getStudent().getId())
                .studentName(studentName(attendance.getStudent()))
                .studentProfilePictureUrl(profilePictureUrl(attendance.getStudent()))
                .cohortId(cohort.getId())
                .cohortNumber(cohort.getCohortNumber())
                .programId(attendance.getProgram().getId())
                .programName(attendance.getProgram().getProgramName())
                .attendanceStatus(attendance.getAttendanceStatus().name())
                .checkInTime(attendance.getCheckInTime())
                .remarks(attendance.getRemarks())
                .attendanceRecordedDate(attendance.getAttendanceRecordedDate())
                .graduationDate(graduationDate)
                .daysRemainingUntilGraduation(
                        (int) Math.max(0, ChronoUnit.DAYS.between(today, graduationDate)))
                .recordedById(attendance.getRecordedById())
                .recordedByName(attendance.getRecordedByName())
                .createdAt(toBusinessTime(attendance.getCreatedAt(), businessZone))
                .updatedAt(toBusinessTime(attendance.getUpdatedAt(), businessZone))
                .build();
    }

    public static AttendanceAlertResponse toAlertResponse(AttendanceAlert alert) {
        return AttendanceAlertResponse.builder()
                .alertId(alert.getId())
                .alertType(alert.getAlertType())
                .status(alert.getStatus())
                .absenceCount(alert.getAbsenceCount())
                .studentId(alert.getStudent().getId())
                .studentName(studentName(alert.getStudent()))
                .studentProfilePictureUrl(profilePictureUrl(alert.getStudent()))
                .cohortId(alert.getCohort().getId())
                .cohortNumber(alert.getCohort().getCohortNumber())
                .programId(alert.getProgram().getId())
                .programName(alert.getProgram().getProgramName())
                .triggeredOnDate(alert.getTriggeredOnDate())
                .triggeredByName(alert.getTriggeredByName())
                .createdAt(alert.getCreatedAt())
                .resolvedAt(alert.getResolvedAt())
                .studentNotifiedAt(alert.getStudentNotifiedAt())
                .trainerNotifiedAt(alert.getTrainerNotifiedAt())
                .build();
    }

    /** The student's profile picture, kept on their login account; null when none. */
    public static String profilePictureUrl(Student student) {
        return student.getUser() == null ? null : student.getUser().getProfilePictureUrl();
    }

    /** Invited students have no name until they complete their profile; fall back to email. */
    public static String studentName(Student student) {
        String first = student.getStudentFirstName();
        String last = student.getStudentLastName();
        if (first == null && last == null) return student.getEmail();
        return ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim();
    }

    public static String displayName(AppUser user) {
        return user.getFullName() != null && !user.getFullName().isBlank()
                ? user.getFullName()
                : user.getUsername();
    }
}
