package com.shecancode.attendence.registration.controller;

import com.shecancode.attendence.registration.service.StudentSyncPublisher;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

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
}
