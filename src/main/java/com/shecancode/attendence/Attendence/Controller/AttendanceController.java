package com.shecancode.attendence.Attendence.Controller;

import com.shecancode.attendence.Attendence.Service.AttendanceService;
import com.shecancode.attendence.Attendence.Service.UnmarkedAttendanceService;
import com.shecancode.attendence.Attendence.dao.UnmarkedAttendanceResponse;
import io.swagger.v3.oas.annotations.Parameter;
import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.dao.AttendanceEntryRequest;
import com.shecancode.attendence.Attendence.dao.AttendanceReportResponse;
import com.shecancode.attendence.Attendence.dao.AttendanceRegisterRequest;
import com.shecancode.attendence.Attendence.dao.AttendanceRegisterResponse;
import com.shecancode.attendence.Attendence.dao.CohortAttendanceSummaryResponse;
import com.shecancode.attendence.Attendence.dao.CohortRegisterResponse;
import com.shecancode.attendence.Attendence.dao.StudentAttendanceHistoryResponse;
import com.shecancode.attendence.Attendence.dao.StudentAttendanceSaveResponse;
import com.shecancode.attendence.auth.model.AppUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/programs/{programId}/cohorts/{cohortId}/attendance")
@Validated
@Tag(name = "Attendance")
public class AttendanceController {
    private final AttendanceService attendanceService;
    private final UnmarkedAttendanceService unmarkedService;

    public AttendanceController(AttendanceService attendanceService, UnmarkedAttendanceService unmarkedService) {
        this.attendanceService = attendanceService;
        this.unmarkedService = unmarkedService;
    }

    @GetMapping("/unmarked")
    @Operation(summary = "Students not marked on a day their group met",
            description = "Student, group, track, date and the trainer who took that day's register, for the month "
                    + "(yyyy-MM, default this month). Each listed day counts as an absence, in the score and in the "
                    + "stipend, until it is filled in. Trainers can fill them in for this month and last month.")
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<UnmarkedAttendanceResponse> getUnmarked(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(required = false) UUID groupId) {

        return ResponseEntity.ok(unmarkedService.findUnmarked(programId, cohortId, month, groupId));
    }

    @PutMapping("/sessions/{date}")
    @Operation(summary = "Save the register for a date (ADMIN or TRAINER)",
            description = "Creates or updates attendance for the listed students on this date. Safe to call repeatedly. " +
                    "Trainers save today's register, and may fill in unmarked students on earlier days of this or last month on which the group met; admins can save any date. Students who are unknown, " +
                    "in another cohort or dropped out are returned in `skipped`. Alerts raised by this save are " +
                    "returned in `alertsRaised` and emailed to the student and recorder. Refused (409) while the " +
                    "cohort or its program is closed.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Register saved"),
            @ApiResponse(responseCode = "400", description = "Validation failed (future date, outside cohort dates, " +
                    "missing check-in time, duplicate student, cohort not in program)", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is a STUDENT, or a TRAINER saving a day other than today", content = @Content),
            @ApiResponse(responseCode = "404", description = "Cohort not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "Cohort is closed, or someone else saved this register at the same moment", content = @Content),
            @ApiResponse(responseCode = "412", description = "If-Match / expectedRevision is not the register's current "
                    + "revision: someone else changed it since you loaded it. The current revision is in the ETag header.",
                    content = @Content)
    })
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER')")
    public ResponseEntity<AttendanceRegisterResponse> saveRegister(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Group the register is for; optional when the cohort has one group")
            @RequestParam(required = false) UUID groupId,
            @Parameter(description = "Optional: the register's ETag (revision) from GET, e.g. \"3\". The save is refused "
                    + "with 412 when the register has changed since.")
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody AttendanceRegisterRequest request,
            @AuthenticationPrincipal AppUser caller) {

        AttendanceRegisterResponse saved = attendanceService.saveRegister(
                programId, cohortId, groupId, date, request, caller, parseRevision(ifMatch));
        return ResponseEntity.ok().eTag(Long.toString(saved.getRevision())).body(saved);
    }

    /** An If-Match value ("3", W/"3" or 3) as a revision; null when absent or "*". */
    static Long parseRevision(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank() || ifMatch.trim().equals("*")) {
            return null;
        }
        String value = ifMatch.trim();
        if (value.startsWith("W/")) value = value.substring(2);
        value = value.replace("\"", "").trim();
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new com.shecancode.attendence.registration.Exception.FieldValidationException(
                    "If-Match", "Must be the register's revision (ETag) as returned by GET");
        }
    }

    @PutMapping("/sessions/{date}/students/{studentId}")
    @Operation(summary = "Save one student's attendance for a date (ADMIN or TRAINER)",
            description = "Records or re-records a single student's attendance. Same rules as the full register " +
                    "(trainers: today only), but a student who is unknown, in another cohort or dropped out is an error.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Attendance saved"),
            @ApiResponse(responseCode = "400", description = "Validation failed (missing status, missing check-in time, " +
                    "future date, outside cohort dates, cohort not in program)", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is a STUDENT, or a TRAINER saving a day other than today", content = @Content),
            @ApiResponse(responseCode = "404", description = "Cohort or student not found, or student not in this cohort", content = @Content),
            @ApiResponse(responseCode = "409", description = "Student has dropped out, or a concurrent save; retry", content = @Content)
    })
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER')")
    public ResponseEntity<StudentAttendanceSaveResponse> saveStudentAttendance(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PathVariable UUID studentId,
            @Valid @RequestBody AttendanceEntryRequest request,
            @AuthenticationPrincipal AppUser caller) {

        return ResponseEntity.ok(attendanceService.saveStudentAttendance(programId, cohortId, date, studentId, request, caller));
    }

    @GetMapping("/sessions/{date}")
    @Operation(summary = "Get the register for a date (ADMIN or TRAINER)",
            description = "Lists every enrolled student with their status for the date; students not marked yet have a null status. "
                    + "`revision` (also the ETag header) identifies this version of the register: send it back as If-Match "
                    + "when saving to avoid overwriting someone else's changes.")
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<CohortRegisterResponse> getRegister(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Group the register is for; optional when the cohort has one group")
            @RequestParam(required = false) UUID groupId) {

        CohortRegisterResponse register = attendanceService.getRegister(programId, cohortId, groupId, date);
        return ResponseEntity.ok().eTag(Long.toString(register.getRevision())).body(register);
    }

    @GetMapping
    @Operation(summary = "Cohort attendance for a date range (ADMIN or TRAINER)",
            description = "Records newest first with totals. from/to default to the last 30 days ending today; " +
                    "a range can cover at most 366 days. Optionally filter by studentId and status.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Report returned"),
            @ApiResponse(responseCode = "400", description = "from after to, range too long, or cohort not in program", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is a STUDENT", content = @Content),
            @ApiResponse(responseCode = "404", description = "Cohort not found", content = @Content)
    })
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<AttendanceReportResponse> getCohortAttendance(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID studentId,
            @RequestParam(required = false) AttendanceStatus status) {

        return ResponseEntity.ok(attendanceService.getCohortAttendance(programId, cohortId, from, to, studentId, status));
    }

    @GetMapping("/summary")
    @Operation(summary = "Cohort attendance summary (ADMIN or TRAINER)",
            description = "Attendance percentage, color, consecutive absences and active alerts for every enrolled student.")
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<CohortAttendanceSummaryResponse> getSummary(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId) {

        return ResponseEntity.ok(attendanceService.getCohortSummary(programId, cohortId));
    }

    @GetMapping("/students/{studentId}")
    @Operation(summary = "A student's attendance history (ADMIN or TRAINER)",
            description = "Every recorded session for the student, newest first, with their current score.")
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<StudentAttendanceHistoryResponse> getStudentHistory(
            @PathVariable UUID programId,
            @PathVariable UUID cohortId,
            @PathVariable UUID studentId) {

        return ResponseEntity.ok(attendanceService.getStudentHistory(programId, cohortId, studentId));
    }
}
