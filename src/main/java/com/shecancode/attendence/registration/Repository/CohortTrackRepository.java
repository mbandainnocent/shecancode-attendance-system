package com.shecancode.attendence.registration.Repository;

import com.shecancode.attendence.registration.Model.CohortTrack;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CohortTrackRepository extends JpaRepository<CohortTrack, UUID> {
}
