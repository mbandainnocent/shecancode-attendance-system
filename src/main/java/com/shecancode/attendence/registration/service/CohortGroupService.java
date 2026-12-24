package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.registration.Exception.ReadOnlyException;
import com.shecancode.attendence.registration.Exception.ResourceInUseException;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Mapper.CohortMapper;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.Model.CohortTrack;
import com.shecancode.attendence.registration.Repository.CohortGroupRepository;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.CohortTrackRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.dao.GroupRequest;
import com.shecancode.attendence.registration.dao.GroupResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Groups and tracks of a cohort: Cohort -> Groups -> Tracks. A cohort without groups
 * has one default group with one default track, so the rest of the system never needs
 * a special case. No weekdays or schedules are stored.
 */
@Slf4j
@Service
@Transactional
public class CohortGroupService {

    private final CohortRepository cohortRepository;
    private final CohortGroupRepository groupRepository;
    private final CohortTrackRepository trackRepository;
    private final StudentRepository studentRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRepository attendanceRepository;

    public CohortGroupService(CohortRepository cohortRepository, CohortGroupRepository groupRepository,
                              CohortTrackRepository trackRepository, StudentRepository studentRepository,
                              AttendanceSessionRepository sessionRepository, AttendanceRepository attendanceRepository) {
        this.cohortRepository = cohortRepository;
        this.groupRepository = groupRepository;
        this.trackRepository = trackRepository;
        this.studentRepository = studentRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
    }

    /** A student's place in a cohort. */
    public record Placement(CohortGroup group, CohortTrack track) {
    }

    /**
     * Validates the create-cohort answer and builds the groups onto the (new) cohort.
     * hasGroups false or null gives one default group with one default track.
     */
    public static void buildStructure(Cohort cohort, Boolean hasGroups, List<GroupRequest> groups) {
        List<GroupRequest> requested = groups == null ? List.of() : groups;
        if (!Boolean.TRUE.equals(hasGroups)) {
            if (!requested.isEmpty()) {
                throw new IllegalArgumentException("groups were sent but hasGroups is not true");
            }
            cohort.setHasGroups(false);
            CohortGroup group = CohortGroup.builder().name(CohortGroup.DEFAULT_NAME).build();
            group.addTrack(CohortTrack.builder().name(CohortTrack.DEFAULT_NAME).build());
            cohort.addGroup(group);
            return;
        }
        if (requested.isEmpty()) {
            throw new IllegalArgumentException("A cohort with groups needs at least one group");
        }
        Set<String> groupNames = new HashSet<>();
        for (GroupRequest request : requested) {
            String name = clean(request.getName(), "Group name");
            if (!groupNames.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Group name '" + name + "' is used twice");
            }
            List<String> tracks = request.getTracks() == null ? List.of() : request.getTracks();
            if (tracks.isEmpty()) {
                throw new IllegalArgumentException("Group '" + name + "' needs at least one track");
            }
            CohortGroup group = CohortGroup.builder().name(name).build();
            Set<String> trackNames = new HashSet<>();
            for (String track : tracks) {
                String trackName = clean(track, "Track name");
                if (!trackNames.add(trackName.toLowerCase(Locale.ROOT))) {
                    throw new IllegalArgumentException("Track '" + trackName + "' is used twice in group '" + name + "'");
                }
                group.addTrack(CohortTrack.builder().name(trackName).build());
            }
            cohort.addGroup(group);
        }
        cohort.setHasGroups(true);
    }

    /**
     * Resolves where a student goes in a cohort. groupId may be omitted when the cohort has
     * one group, trackId when the group has one track.
     */
    public static Placement resolvePlacement(Cohort cohort, UUID groupId, UUID trackId) {
        List<CohortGroup> groups = cohort.getGroups();
        if (groups == null || groups.isEmpty()) {
            throw new IllegalStateException("Cohort " + cohort.getCohortNumber() + " has no groups");
        }
        CohortGroup group;
        if (groupId == null) {
            if (groups.size() > 1) {
                throw new IllegalArgumentException("groupId is required: cohort " + cohort.getCohortNumber()
                        + " has " + groups.size() + " groups");
            }
            group = groups.get(0);
        } else {
            group = groups.stream().filter(g -> g.getId().equals(groupId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Group " + groupId + " is not a group of cohort " + cohort.getCohortNumber()));
        }
        CohortTrack track;
        if (trackId == null) {
            if (group.getTracks().size() != 1) {
                throw new IllegalArgumentException("trackId is required: group '" + group.getName()
                        + "' has " + group.getTracks().size() + " tracks");
            }
            track = group.getTracks().get(0);
        } else {
            track = group.getTracks().stream().filter(t -> t.getId().equals(trackId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Track " + trackId + " is not a track of group '" + group.getName() + "'"));
        }
        return new Placement(group, track);
    }

    /** The group a register is for: groupId may be omitted when the cohort has one group. */
    public static CohortGroup resolveGroup(Cohort cohort, UUID groupId) {
        List<CohortGroup> groups = cohort.getGroups();
        if (groupId == null) {
            if (groups == null || groups.size() != 1) {
                throw new IllegalArgumentException("groupId is required: cohort " + cohort.getCohortNumber()
                        + " has " + (groups == null ? 0 : groups.size()) + " groups");
            }
            return groups.get(0);
        }
        return groups.stream().filter(g -> g.getId().equals(groupId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Group " + groupId + " is not a group of cohort " + cohort.getCohortNumber()));
    }

    @Transactional(readOnly = true)
    public List<GroupResponse> getGroups(UUID cohortId) {
        return findCohort(cohortId).getGroups().stream().map(CohortMapper::toGroupResponse).toList();
    }

    /** Adding a group to a cohort created without groups turns its default group into a normal one. */
    public GroupResponse addGroup(UUID cohortId, GroupRequest request) {
        Cohort cohort = writableCohort(cohortId);
        String name = clean(request.getName(), "Group name");
        requireUniqueGroupName(cohort, name, null);
        List<String> tracks = request.getTracks() == null || request.getTracks().isEmpty()
                ? List.of(CohortTrack.DEFAULT_NAME) : request.getTracks();
        CohortGroup group = CohortGroup.builder().name(name).build();
        Set<String> trackNames = new HashSet<>();
        for (String track : tracks) {
            String trackName = clean(track, "Track name");
            if (!trackNames.add(trackName.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Track '" + trackName + "' is used twice");
            }
            group.addTrack(CohortTrack.builder().name(trackName).build());
        }
        cohort.addGroup(group);
        cohort.setHasGroups(true);
        // Persist the group itself: saving the cohort would merge it and leave this instance without its ids.
        groupRepository.saveAndFlush(group);
        log.info("Group '{}' added to cohort {}", name, cohortId);
        return CohortMapper.toGroupResponse(group);
    }

    public GroupResponse renameGroup(UUID cohortId, UUID groupId, String newName) {
        Cohort cohort = writableCohort(cohortId);
        CohortGroup group = resolveGroup(cohort, groupId);
        String name = clean(newName, "Group name");
        requireUniqueGroupName(cohort, name, groupId);
        group.setName(name);
        groupRepository.save(group);
        return CohortMapper.toGroupResponse(group);
    }

    /** Only an unused group can be deleted, and never the last one. */
    public void deleteGroup(UUID cohortId, UUID groupId) {
        Cohort cohort = writableCohort(cohortId);
        CohortGroup group = resolveGroup(cohort, groupId);
        if (cohort.getGroups().size() == 1) {
            throw new ResourceInUseException("A cohort always has at least one group");
        }
        long students = studentRepository.countByGroup_IdAndDeletedAtIsNull(groupId);
        if (students > 0) {
            throw new ResourceInUseException("Group '" + group.getName() + "' still has " + students + " student(s)");
        }
        if (sessionRepository.existsByGroupId(groupId)) {
            throw new ResourceInUseException("Group '" + group.getName() + "' has attendance and cannot be deleted");
        }
        cohort.getGroups().remove(group);
        cohortRepository.save(cohort);
    }

    public GroupResponse addTrack(UUID cohortId, UUID groupId, String trackName) {
        Cohort cohort = writableCohort(cohortId);
        CohortGroup group = resolveGroup(cohort, groupId);
        String name = clean(trackName, "Track name");
        requireUniqueTrackName(group, name, null);
        CohortTrack track = CohortTrack.builder().name(name).build();
        group.addTrack(track);
        trackRepository.saveAndFlush(track);
        return CohortMapper.toGroupResponse(group);
    }

    public GroupResponse renameTrack(UUID cohortId, UUID groupId, UUID trackId, String newName) {
        Cohort cohort = writableCohort(cohortId);
        CohortGroup group = resolveGroup(cohort, groupId);
        CohortTrack track = findTrack(group, trackId);
        String name = clean(newName, "Track name");
        requireUniqueTrackName(group, name, trackId);
        track.setName(name);
        trackRepository.save(track);
        return CohortMapper.toGroupResponse(group);
    }

    public void deleteTrack(UUID cohortId, UUID groupId, UUID trackId) {
        Cohort cohort = writableCohort(cohortId);
        CohortGroup group = resolveGroup(cohort, groupId);
        CohortTrack track = findTrack(group, trackId);
        if (group.getTracks().size() == 1) {
            throw new ResourceInUseException("A group always has at least one track");
        }
        long students = studentRepository.countByTrack_IdAndDeletedAtIsNull(trackId);
        if (students > 0) {
            throw new ResourceInUseException("Track '" + track.getName() + "' still has " + students + " student(s)");
        }
        if (attendanceRepository.existsByTrackId(trackId)) {
            throw new ResourceInUseException("Track '" + track.getName() + "' has attendance and cannot be deleted");
        }
        group.getTracks().remove(track);
        groupRepository.save(group);
    }

    private Cohort findCohort(UUID cohortId) {
        return cohortRepository.findByIdAndDeletedAtIsNull(cohortId)
                .orElseThrow(() -> new ResourceNotFoundException("Cohort not found: " + cohortId));
    }

    private Cohort writableCohort(UUID cohortId) {
        Cohort cohort = findCohort(cohortId);
        if (cohort.isReadOnly()) {
            throw new ReadOnlyException("Cohort " + cohort.getCohortNumber() + " is closed; reopen it to change its groups.");
        }
        return cohort;
    }

    private static CohortTrack findTrack(CohortGroup group, UUID trackId) {
        return group.getTracks().stream().filter(t -> t.getId().equals(trackId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Track " + trackId + " is not a track of group '" + group.getName() + "'"));
    }

    private static void requireUniqueGroupName(Cohort cohort, String name, UUID except) {
        boolean taken = cohort.getGroups().stream().anyMatch(g -> !g.getId().equals(except)
                && g.getName().equalsIgnoreCase(name));
        if (taken) throw new IllegalArgumentException("Cohort already has a group named '" + name + "'");
    }

    private static void requireUniqueTrackName(CohortGroup group, String name, UUID except) {
        boolean taken = group.getTracks().stream().anyMatch(t -> !t.getId().equals(except)
                && t.getName().equalsIgnoreCase(name));
        if (taken) throw new IllegalArgumentException("Group '" + group.getName() + "' already has a track named '" + name + "'");
    }

    private static String clean(String value, String what) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(what + " is required");
        return value.trim();
    }
}
