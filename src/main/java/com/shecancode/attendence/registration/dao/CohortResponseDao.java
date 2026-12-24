package com.shecancode.attendence.registration.dao;

import lombok.*;

import com.shecancode.attendence.registration.Enum.LifecycleStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Builder
@Data
@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class CohortResponseDao {
    private UUID cohortId;
    private String cohortNumber;
    private LocalDate startDate;
    private LocalDate endDate;
    private UUID programId;
    private String programName;
    private LifecycleStatus status;
    private boolean stipendEligible;
    // True when the cohort or its program is closed.
    private boolean readOnly;
    private BigDecimal stipendAmount;
    private String stipendCurrency;
    private boolean hasGroups;
    // ACTIVE students of the cohort.
    private Long participantCount;
    private List<GroupResponse> groups;

}
