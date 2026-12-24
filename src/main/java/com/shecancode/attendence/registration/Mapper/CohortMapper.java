package com.shecancode.attendence.registration.Mapper;

import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.dao.GroupResponse;
import java.util.List;

import com.shecancode.attendence.registration.dao.CohortRequestDao;
import com.shecancode.attendence.registration.dao.CohortResponseDao;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.Program;

public class CohortMapper {

    public static CohortResponseDao toCohortResponseDao(Cohort cohort) {
        if (cohort == null)
            return null;

        Program program = cohort.getProgram();
        return CohortResponseDao.builder()
                .cohortId(cohort.getId())
                .cohortNumber(cohort.getCohortNumber())
                .startDate(cohort.getStartDate())
                .endDate(cohort.getEndDate())
                .programId(program != null ? program.getId() : null)
                .programName(program != null ? program.getProgramName() : null)
                .status(cohort.getStatus())
                .stipendEligible(cohort.isStipendEligible())
                .stipendAmount(cohort.getStipendAmount())
                .stipendCurrency(cohort.getStipendCurrency())
                .hasGroups(cohort.isHasGroups())
                .groups(cohort.getGroups() == null ? List.of()
                        : cohort.getGroups().stream().map(CohortMapper::toGroupResponse).toList())
                .readOnly(cohort.isReadOnly())
                .build();
    }

    public static GroupResponse toGroupResponse(CohortGroup group) {
        return new GroupResponse(group.getId(), group.getName(), group.getTracks().stream()
                .map(t -> new GroupResponse.TrackResponse(t.getId(), t.getName()))
                .toList());
    }


    public static Cohort toEntityCohort(CohortRequestDao requestDao) {

        return Cohort.builder()
                .cohortNumber(requestDao.getCohortNumber())
                .startDate(requestDao.getStartDate())
                .endDate(requestDao.getEndDate())
                .stipendEligible(Boolean.TRUE.equals(requestDao.getStipendEligible()))
                .stipendAmount(Boolean.TRUE.equals(requestDao.getStipendEligible()) ? requestDao.getStipendAmount() : null)
                .build();
    }
}
