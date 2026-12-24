package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.dao.GroupRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CohortGroupServiceTest {

    @Test
    void cohortWithoutGroupsGetsOneDefaultGroupAndTrack() {
        Cohort cohort = Cohort.builder().cohortNumber("C1").build();

        CohortGroupService.buildStructure(cohort, false, null);

        assertFalse(cohort.isHasGroups());
        assertEquals(1, cohort.getGroups().size());
        CohortGroup group = cohort.getGroups().get(0);
        assertEquals("Default", group.getName());
        assertEquals(List.of("General"), group.getTracks().stream().map(t -> t.getName()).toList());
        // Students need no group or track: the only ones are used.
        CohortGroupService.Placement placement = CohortGroupService.resolvePlacement(cohort, null, null);
        assertSame(group, placement.group());
    }

    @Test
    void cohortWithGroupsKeepsGroupsAndTracksInOrder() {
        Cohort cohort = Cohort.builder().cohortNumber("C1").build();

        CohortGroupService.buildStructure(cohort, true, List.of(
                GroupRequest.builder().name(" Group A ").tracks(List.of("Frontend", "Backend")).build(),
                GroupRequest.builder().name("Group B").tracks(List.of("Data")).build()));

        assertTrue(cohort.isHasGroups());
        assertEquals(List.of("Group A", "Group B"), cohort.getGroups().stream().map(CohortGroup::getName).toList());
        assertEquals(1, cohort.getGroups().get(1).getSortOrder());
        assertEquals("Backend", cohort.getGroups().get(0).getTracks().get(1).getName());
    }

    @Test
    void invalidStructuresAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.buildStructure(
                Cohort.builder().build(), true, List.of()));
        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.buildStructure(
                Cohort.builder().build(), true, List.of(GroupRequest.builder().name("A").tracks(List.of()).build())));
        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.buildStructure(
                Cohort.builder().build(), true, List.of(
                        GroupRequest.builder().name("A").tracks(List.of("X")).build(),
                        GroupRequest.builder().name("a").tracks(List.of("Y")).build())));
        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.buildStructure(
                Cohort.builder().build(), true, List.of(GroupRequest.builder().name("A").tracks(List.of("X", "x")).build())));
        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.buildStructure(
                Cohort.builder().build(), false, List.of(GroupRequest.builder().name("A").tracks(List.of("X")).build())));
    }

    @Test
    void severalGroupsOrTracksRequireAnExplicitPlacement() {
        Cohort cohort = Cohort.builder().cohortNumber("C1").build();
        CohortGroupService.buildStructure(cohort, true, List.of(
                GroupRequest.builder().name("A").tracks(List.of("Frontend", "Backend")).build(),
                GroupRequest.builder().name("B").tracks(List.of("Data")).build()));
        cohort.getGroups().forEach(g -> { g.setId(UUID.randomUUID()); g.getTracks().forEach(t -> t.setId(UUID.randomUUID())); });
        CohortGroup a = cohort.getGroups().get(0), b = cohort.getGroups().get(1);

        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.resolvePlacement(cohort, null, null));
        assertThrows(IllegalArgumentException.class, () -> CohortGroupService.resolvePlacement(cohort, a.getId(), null));
        assertThrows(IllegalArgumentException.class,
                () -> CohortGroupService.resolvePlacement(cohort, b.getId(), a.getTracks().get(0).getId()));
        assertEquals("Data", CohortGroupService.resolvePlacement(cohort, b.getId(), null).track().getName());
    }
}
