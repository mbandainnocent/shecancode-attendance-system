package com.shecancode.attendence.registration.Repository;

import com.shecancode.attendence.registration.Model.CohortGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CohortGroupRepository extends JpaRepository<CohortGroup, UUID> {

    List<CohortGroup> findByCohort_IdOrderBySortOrderAsc(UUID cohortId);
}
