package com.shecancode.attendence.registration.controller;

import com.shecancode.attendence.registration.dao.GroupRequest;
import com.shecancode.attendence.registration.dao.GroupResponse;
import com.shecancode.attendence.registration.dao.NameRequest;
import com.shecancode.attendence.registration.service.CohortGroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Groups and tracks of a cohort. Groups are set when the cohort is created; these endpoints change them later. */
@RestController
@RequestMapping("/api/v1/cohort/{cohortId}/groups")
@Tag(name = "Administration")
public class CohortGroupController {

    private final CohortGroupService groupService;

    public CohortGroupController(CohortGroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    @Operation(summary = "List the cohort's groups and their tracks")
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<List<GroupResponse>> getGroups(@PathVariable UUID cohortId) {
        return ResponseEntity.ok(groupService.getGroups(cohortId));
    }

    @PostMapping
    @Operation(summary = "Add a group (ADMIN only)",
            description = "Tracks default to one 'General' track. Adding a group to a cohort created without "
                    + "groups keeps its default group (rename it if needed).")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GroupResponse> addGroup(@PathVariable UUID cohortId, @Valid @RequestBody GroupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.addGroup(cohortId, request));
    }

    @PatchMapping("/{groupId}")
    @Operation(summary = "Rename a group (ADMIN only)")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GroupResponse> renameGroup(@PathVariable UUID cohortId, @PathVariable UUID groupId,
                                                     @Valid @RequestBody NameRequest request) {
        return ResponseEntity.ok(groupService.renameGroup(cohortId, groupId, request.getName()));
    }

    @DeleteMapping("/{groupId}")
    @Operation(summary = "Delete an unused group (ADMIN only)",
            description = "Refused (409) while it has students or attendance, or when it is the cohort's last group.")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteGroup(@PathVariable UUID cohortId, @PathVariable UUID groupId) {
        groupService.deleteGroup(cohortId, groupId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{groupId}/tracks")
    @Operation(summary = "Add a track to a group (ADMIN only)")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GroupResponse> addTrack(@PathVariable UUID cohortId, @PathVariable UUID groupId,
                                                  @Valid @RequestBody NameRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.addTrack(cohortId, groupId, request.getName()));
    }

    @PatchMapping("/{groupId}/tracks/{trackId}")
    @Operation(summary = "Rename a track (ADMIN only)")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GroupResponse> renameTrack(@PathVariable UUID cohortId, @PathVariable UUID groupId,
                                                     @PathVariable UUID trackId, @Valid @RequestBody NameRequest request) {
        return ResponseEntity.ok(groupService.renameTrack(cohortId, groupId, trackId, request.getName()));
    }

    @DeleteMapping("/{groupId}/tracks/{trackId}")
    @Operation(summary = "Delete an unused track (ADMIN only)",
            description = "Refused (409) while it has students or attendance, or when it is the group's last track.")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteTrack(@PathVariable UUID cohortId, @PathVariable UUID groupId,
                                            @PathVariable UUID trackId) {
        groupService.deleteTrack(cohortId, groupId, trackId);
        return ResponseEntity.noContent().build();
    }
}
