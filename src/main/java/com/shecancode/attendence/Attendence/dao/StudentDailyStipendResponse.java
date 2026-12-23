package com.shecancode.attendence.Attendence.dao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/** Current month's daily stipend rate, based on the cohort stipend and its class sessions. */
public record StudentDailyStipendResponse(
        UUID studentId,
        YearMonth period,
        BigDecimal monthlyStipendAmount,
        BigDecimal dailyAmount,
        String currency,
        int classDays,
        LocalDate calculatedThrough
) {}
