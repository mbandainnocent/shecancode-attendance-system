package com.shecancode.attendence.registration.dao;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "A group of a cohort and the tracks it contains. No schedule is stored: "
        + "a group's class days are the days attendance is taken for it.")
public class GroupRequest {

    @NotBlank(message = "Group name is required")
    @Size(max = 100)
    @Schema(example = "Group A")
    private String name;

    @Schema(example = "[\"Frontend\", \"Backend\"]",
            description = "Track names of the group. At least one when creating a cohort with groups.")
    private List<@NotBlank(message = "Track name is required") @Size(max = 100) String> tracks;
}
