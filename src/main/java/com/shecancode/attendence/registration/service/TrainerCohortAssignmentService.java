package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.registration.Exception.CohortNotFoundException;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.TrainerCohortAssignment;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.TrainerCohortAssignmentRepository;
import com.shecancode.attendence.registration.dao.TrainerAssignmentResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TrainerCohortAssignmentService {
    private final CohortRepository cohortRepository;
    private final UserRepository userRepository;
    private final TrainerCohortAssignmentRepository assignmentRepository;

    public TrainerCohortAssignmentService(CohortRepository cohortRepository, UserRepository userRepository,
                                          TrainerCohortAssignmentRepository assignmentRepository) {
        this.cohortRepository = cohortRepository;
        this.userRepository = userRepository;
        this.assignmentRepository = assignmentRepository;
    }

    @Transactional(readOnly = true)
    public List<TrainerAssignmentResponse> list(UUID cohortId) {
        requireCohort(cohortId);
        return assignmentRepository.findByCohortIdWithTrainer(cohortId).stream()
                .map(a -> new TrainerAssignmentResponse(a.getTrainer().getId(), a.getTrainer().getFullName(),
                        a.getTrainer().getUsername(), a.getAssignedAt())).toList();
    }

    @Transactional
    public List<TrainerAssignmentResponse> assign(UUID cohortId, UUID trainerId) {
        Cohort cohort = requireCohort(cohortId);
        AppUser trainer = userRepository.findById(trainerId)
                .filter(u -> u.getRole() == Role.TRAINER)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer account was not found: " + trainerId));
        if (!assignmentRepository.existsByTrainer_IdAndCohort_Id(trainerId, cohortId)) {
            assignmentRepository.save(new TrainerCohortAssignment(trainer, cohort));
        }
        return list(cohortId);
    }

    @Transactional
    public List<TrainerAssignmentResponse> revoke(UUID cohortId, UUID trainerId) {
        requireCohort(cohortId);
        assignmentRepository.deleteByTrainer_IdAndCohort_Id(trainerId, cohortId);
        return list(cohortId);
    }

    @Transactional(readOnly = true)
    public List<UUID> cohortIdsForTrainer(UUID trainerId) {
        return assignmentRepository.findCohortIdsByTrainerId(trainerId);
    }

    @Transactional(readOnly = true)
    public boolean hasAccess(UUID trainerId, UUID cohortId) {
        return assignmentRepository.existsByTrainer_IdAndCohort_Id(trainerId, cohortId);
    }

    private Cohort requireCohort(UUID cohortId) {
        return cohortRepository.findByIdAndDeletedAtIsNull(cohortId)
                .orElseThrow(() -> new CohortNotFoundException("Cohort not found: " + cohortId));
    }
}
