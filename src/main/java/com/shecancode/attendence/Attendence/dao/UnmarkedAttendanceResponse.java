package com.shecancode.attendence.Attendence.dao;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Students with no record on a day their group met. Each of these days counts as an
 * absence in the score and in the stipend until someone fills it in.
 */
public record UnmarkedAttendanceResponse(
        UUID programId,
        UUID cohortId,
        String cohortNumber,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM") YearMonth month,
        int total,
        List<UnmarkedDay> unmarked
) {
    public record UnmarkedDay(
            UUID studentId,
            String studentName,
            String studentProfilePictureUrl,
            UUID groupId,
            String groupName,
            UUID trackId,
            String trackName,
            LocalDate date,
            // Whoever took the group's register that day.
            String trainerName
    ) {
    }
}
