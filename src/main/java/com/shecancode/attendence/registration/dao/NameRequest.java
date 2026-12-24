package com.shecancode.attendence.registration.dao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NameRequest {

    @NotBlank(message = "name is required")
    @Size(max = 100)
    private String name;
}
