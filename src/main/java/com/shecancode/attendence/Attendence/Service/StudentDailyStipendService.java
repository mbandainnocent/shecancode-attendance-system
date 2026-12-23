package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.Attendence.dao.StudentDailyStipendResponse;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;

@Service
public class StudentDailyStipendService {
    private final StudentRepository studentRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final Clock clock;

    public StudentDailyStipendService(StudentRepository studentRepository,
                                      AttendanceSessionRepository sessionRepository, Clock clock) {
        this.studentRepository = studentRepository;
        this.sessionRepository = sessionRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public StudentDailyStipendResponse getDailyStipend(String username) {
        var student = studentRepository.findByUser_UsernameAndDeletedAtIsNull(username)
                .orElseThrow(() -> new ResourceNotFoundException("Student record not found for this account"));
        var cohort = student.getCohort();
        if (cohort == null || !cohort.isStipendEligible() || cohort.getStipendAmount() == null) {
            throw new ResourceNotFoundException("No stipend is configured for this student");
        }

        YearMonth period = YearMonth.now(clock);
        LocalDate today = LocalDate.now(clock);
        LocalDate through = period.equals(YearMonth.from(today)) ? today : period.atEndOfMonth();
        // Sessions of every group they were in this month, each only while they were in it.
        int classDays = student.getGroup() == null ? 0 : GroupClassDays.of(
                student.getGroup().getId(), student.getGroupMoves(),
                group -> sessionRepository.findByGroupIdInAndSessionDateBetween(
                                java.util.List.of(group), period.atDay(1), through).stream()
                        .map(com.shecancode.attendence.Attendence.Model.AttendanceSession::getSessionDate).toList()).size();
        var dailyAmount = classDays == 0 ? null : cohort.getStipendAmount()
                .divide(java.math.BigDecimal.valueOf(classDays), 4, RoundingMode.HALF_UP);

        return new StudentDailyStipendResponse(student.getId(), period, cohort.getStipendAmount(), dailyAmount,
                cohort.getStipendCurrency(), classDays, through);
    }
}
