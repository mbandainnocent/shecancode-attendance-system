package com.shecancode.attendence.registration.Repository;

import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Model.Student;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentRepository extends JpaRepository<Student, UUID>, JpaSpecificationExecutor<Student> {
    boolean existsByEmail(String email);

    Optional<Student> findByEmail(String email);

    Optional<Student> findByUser_UsernameAndDeletedAtIsNull(String username);

    Student findStudentByStatus(Status status);

    Optional<Student> findByIdAndDeletedAtIsNull(UUID id);

    List<Student> findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(UUID cohortId);

    long countByCohort_IdAndDeletedAtIsNull(UUID cohortId);

    long countByGroup_IdAndDeletedAtIsNull(UUID groupId);

    long countByTrack_IdAndDeletedAtIsNull(UUID trackId);

    List<Student> findByDeletedAtIsNull();

    List<Student> findByDeletedAtIsNotNull();

    long countByProgram_IdAndStatusAndDeletedAtIsNull(UUID programId, Status status);

    long countByCohort_IdAndStatusAndDeletedAtIsNull(UUID cohortId, Status status);

    /** (programId, number of students with this status), for list views without one query per program. */
    @Query("select s.program.id, count(s) from Student s where s.deletedAt is null and s.status = :status "
            + "group by s.program.id")
    List<Object[]> countByProgramWithStatus(@Param("status") Status status);

    /** (cohortId, number of students with this status). */
    @Query("select s.cohort.id, count(s) from Student s where s.deletedAt is null and s.status = :status "
            + "group by s.cohort.id")
    List<Object[]> countByCohortWithStatus(@Param("status") Status status);

    @Override
    @EntityGraph(attributePaths = {"program", "cohort", "user"})
    Page<Student> findAll(Specification<Student> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"program", "cohort", "user"})
    List<Student> findAll(Specification<Student> spec, Sort sort);
}
