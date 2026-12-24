package com.shecancode.attendence.Attendence.Repo;

import com.shecancode.attendence.Attendence.Model.AttendanceSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, UUID> {

    boolean existsByGroupId(UUID groupId);

    boolean existsByCohort_Id(UUID cohortId);

    Optional<AttendanceSession> findByGroupIdAndSessionDate(UUID groupId, LocalDate sessionDate);

    List<AttendanceSession> findByGroupIdInAndSessionDateBetween(Collection<UUID> groupIds, LocalDate from, LocalDate to);
}
