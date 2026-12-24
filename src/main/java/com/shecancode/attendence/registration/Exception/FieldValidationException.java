package com.shecancode.attendence.registration.Exception;

import java.util.List;

/**
 * Invalid input tied to one or more request fields. Answered with 400 and a {@code fieldErrors}
 * list, so the frontend can show each message next to its form input. Extends
 * IllegalArgumentException so existing callers that catch that keep working.
 */
public class FieldValidationException extends IllegalArgumentException {

    private final List<ErrorResponse.FieldError> fieldErrors;

    public FieldValidationException(String field, String message) {
        this(List.of(new ErrorResponse.FieldError(field, message)));
    }

    public FieldValidationException(List<ErrorResponse.FieldError> fieldErrors) {
        super(fieldErrors.isEmpty() ? "Invalid input"
                : String.join("; ", fieldErrors.stream().map(e -> e.field() + ": " + e.message()).toList()));
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public List<ErrorResponse.FieldError> getFieldErrors() {
        return fieldErrors;
    }
}
