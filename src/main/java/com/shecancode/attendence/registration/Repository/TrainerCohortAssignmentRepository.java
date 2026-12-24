package com.shecancode.attendence.registration.Repository;

import com.shecancode.attendence.registration.Model.TrainerCohortAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface TrainerCohortAssignmentRepository extends JpaRepository<TrainerCohortAssignment, UUID> {
    boolean existsByTrainer_IdAndCohort_Id(UUID trainerId, UUID cohortId);
    void deleteByTrainer_IdAndCohort_Id(UUID trainerId, UUID cohortId);

    @Query("select a.cohort.id from TrainerCohortAssignment a where a.trainer.id = :trainerId and a.cohort.deletedAt is null")
    List<UUID> findCohortIdsByTrainerId(@Param("trainerId") UUID trainerId);

    @Query("select a from TrainerCohortAssignment a join fetch a.cohort c left join fetch c.program "
            + "where a.trainer.id = :trainerId and c.deletedAt is null order by c.startDate desc, c.cohortNumber")
    List<TrainerCohortAssignment> findByTrainerIdWithCohort(@Param("trainerId") UUID trainerId);

    @Query("select a from TrainerCohortAssignment a join fetch a.trainer where a.cohort.id = :cohortId order by a.trainer.fullName")
    List<TrainerCohortAssignment> findByCohortIdWithTrainer(@Param("cohortId") UUID cohortId);
}
