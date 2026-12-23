package com.shecancode.attendence.registration.Exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * Body of every error response. {@code timestamp} is UTC (ISO-8601 with "Z"). {@code fieldErrors}
 * is present only for input errors that belong to specific request fields.
 */
public record ErrorResponse(Instant timestamp,
                            int status,
                            String error,
                            String message,
                            String path,
                            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> fieldErrors) {

    public ErrorResponse(Instant timestamp, int status, String error, String message, String path) {
        this(timestamp, status, error, message, path, List.of());
    }

    /** One invalid input: the request field (JSON property name, dotted for nested ones) and why. */
    public record FieldError(String field, String message) {}
}
