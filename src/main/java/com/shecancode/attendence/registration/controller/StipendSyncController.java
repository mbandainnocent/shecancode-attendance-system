package com.shecancode.attendence.registration.controller;

import com.shecancode.attendence.registration.service.StudentSyncPublisher;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/stipend-sync")
@Tag(name = "Administration")
public class StipendSyncController {

    private final StudentSyncPublisher syncPublisher;

    public StipendSyncController(StudentSyncPublisher syncPublisher) {
        this.syncPublisher = syncPublisher;
    }

    @PostMapping("/students")
    @Operation(summary = "Re-send every student to the stipend service (ADMIN only)",
            description = "Queues a registration event (with group, track and enrolment dates) for every student, "
                    + "and a status event for dropped-out students. Safe to repeat; the stipend service upserts.")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Integer>> resyncStudents() {
        return ResponseEntity.accepted().body(Map.of("queued", syncPublisher.resyncAll()));
    }

    @PostMapping("/attendance")
    @Operation(summary = "Re-send a cohort's attendance to the stipend service (ADMIN only)",
            description = "Queues every attendance record of the cohort dated from..to (inclusive, at most 366 days) "
                    + "at its current revision. Use it when a stipend was calculated from incomplete attendance: "
                    + "the stipend service stores records it is missing, ignores those it already has, and "
                    + "recalculates the affected months (APPROVED and PAID stipends are never changed). Safe to repeat.")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Integer>> resyncAttendance(
            @RequestParam UUID cohortId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.accepted().body(Map.of("queued", syncPublisher.resyncAttendance(cohortId, from, to)));
    }
}
