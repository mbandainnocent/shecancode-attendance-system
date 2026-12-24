package com.shecancode.attendence.registration.Exception;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.shecancode.attendence.Attendence.Exception.AttendanceConflictException;
import com.shecancode.attendence.Attendence.Exception.AttendanceEditLockedException;
import com.shecancode.attendence.Attendence.Exception.RegisterChangedException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.text.StringEscapeUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Every error is answered with an {@link ErrorResponse}. Input errors tied to request fields carry
 * {@code fieldErrors} ({field, message}) so the frontend can show them next to the inputs.
 * <p>
 * Status codes: 400 invalid input, 401 not authenticated (including expired, spent or revoked
 * refresh tokens), 403 not allowed, 404 not found, 409 conflict with current state, 412 stale
 * revision, 5xx server or upstream failure. Clients may end a session on 401/403 only.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static ResponseEntity<ErrorResponse> respond(HttpStatusCode status, String error, String message,
                                                         HttpServletRequest request,
                                                         List<ErrorResponse.FieldError> fieldErrors) {
        List<ErrorResponse.FieldError> escaped = fieldErrors.stream()
                .map(e -> new ErrorResponse.FieldError(e.field(), StringEscapeUtils.escapeHtml4(e.message())))
                .toList();
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                error,
                StringEscapeUtils.escapeHtml4(message),
                StringEscapeUtils.escapeHtml4(request.getRequestURI()),
                escaped);
        return ResponseEntity.status(status).body(body);
    }

    private static ResponseEntity<ErrorResponse> respond(HttpStatus status, String error, String message,
                                                         HttpServletRequest request) {
        return respond(status, error, message, request, List.of());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFoundException(ResourceNotFoundException ex, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, "Not found", ex.getMessage(), request);
    }

    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<ErrorResponse> handleFieldValidation(FieldValidationException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Validation Failed", ex.getMessage(), request, ex.getFieldErrors());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(InvalidRefreshTokenException ex, HttpServletRequest request) {
        return respond(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage(), request);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(BadCredentialsException ex, HttpServletRequest request) {
        return respond(HttpStatus.UNAUTHORIZED, "Unauthorized", "Invalid email or password.", request);
    }

    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ErrorResponse> handleDisabledAccount(DisabledException ex, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, "Forbidden", "This account has been disabled.", request);
    }

    @ExceptionHandler(AttendanceEditLockedException.class)
    public ResponseEntity<ErrorResponse> handleAttendanceLocked(AttendanceEditLockedException ex, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, "Forbidden", "You do not have permission to perform this action.", request);
    }

    @ExceptionHandler({
            ActivationTokenException.class,
            CohortProgramMismatchException.class
    })
    public ResponseEntity<ErrorResponse> handleBadRequestDomain(RuntimeException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), request);
    }

    @ExceptionHandler({
            CohortNotFoundException.class,
            ProgramNotFoundException.class,
            StudentNotFoundException.class
    })
    public ResponseEntity<ErrorResponse> handleDomainNotFound(RuntimeException ex, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, "Not found", ex.getMessage(), request);
    }

    @ExceptionHandler({
            CohortAlreadyExistException.class,
            EmailAlreadyExistException.class,
            StudentDroppedOutException.class,
            AttendanceConflictException.class,
            ReadOnlyException.class,
            InvalidStatusTransitionException.class,
            ResourceInUseException.class,
            StudentNotActiveException.class,
            AccountAlreadyActivatedException.class
    })
    public ResponseEntity<ErrorResponse> handleConflict(RuntimeException ex, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, "Conflict", ex.getMessage(), request);
    }

    /** The register changed since the caller read it; the current revision is sent back as the ETag. */
    @ExceptionHandler(RegisterChangedException.class)
    public ResponseEntity<ErrorResponse> handleRegisterChanged(RegisterChangedException ex, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.PRECONDITION_FAILED, "Precondition Failed", ex.getMessage(), request);
        return ResponseEntity.status(response.getStatusCode())
                .header(HttpHeaders.ETAG, "\"" + ex.getCurrentRevision() + "\"")
                .body(response.getBody());
    }

    // Never leak email-provider internals to the client.
    @ExceptionHandler(EmailDeliveryException.class)
    public ResponseEntity<ErrorResponse> handleMailException(EmailDeliveryException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_GATEWAY, "Email Delivery Failed",
                "We are sorry, the email was not sent because of a problem on our side. Please try again in a few minutes.", request);
    }

    // Never leak image-provider internals to the client.
    @ExceptionHandler(ImageUploadException.class)
    public ResponseEntity<ErrorResponse> handleImageUpload(ImageUploadException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_GATEWAY, "Image Upload Failed",
                "We are sorry, your photo was not saved because of a problem on our side. Your picture is fine. Please try again later.", request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return respond(HttpStatus.PAYLOAD_TOO_LARGE, "Payload Too Large",
                "Uploaded file is too large. The maximum size is 5 MB.", request);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingPart(MissingServletRequestPartException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", "Missing multipart part: " + ex.getRequestPartName(),
                request, List.of(new ErrorResponse.FieldError(ex.getRequestPartName(), "is required")));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<ErrorResponse.FieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ErrorResponse.FieldError(fe.getField(), fe.getDefaultMessage()))
                .collect(Collectors.toList());
        ex.getBindingResult().getGlobalErrors().forEach(ge ->
                fieldErrors.add(new ErrorResponse.FieldError(ge.getObjectName(), ge.getDefaultMessage())));
        String message = fieldErrors.stream()
                .map(fe -> fe.field() + ": " + fe.message())
                .collect(Collectors.joining("; "));
        return respond(HttpStatus.BAD_REQUEST, "Validation Failed", message, request, fieldErrors);
    }

    /** Malformed JSON, or a value of the wrong type/format (an unknown enum, a bad date). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        if (ex.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
            String field = mapping.getPath().stream()
                    .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                    .collect(Collectors.joining("."))
                    .replace(".[", "[");
            String reason = mapping instanceof InvalidFormatException invalid
                    ? "has an invalid value '" + invalid.getValue() + "'"
                    : "has an invalid value";
            return respond(HttpStatus.BAD_REQUEST, "Validation Failed", field + " " + reason, request,
                    List.of(new ErrorResponse.FieldError(field, reason)));
        }
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", "The request body is missing or is not valid JSON.", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String reason = "has an invalid value '" + ex.getValue() + "'";
        return respond(HttpStatus.BAD_REQUEST, "Validation Failed", ex.getName() + " " + reason, request,
                List.of(new ErrorResponse.FieldError(ex.getName(), reason)));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex,
                                                                HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Validation Failed", ex.getParameterName() + " is required", request,
                List.of(new ErrorResponse.FieldError(ex.getParameterName(), "is required")));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Bad Request", "Missing header: " + ex.getHeaderName(), request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                  HttpServletRequest request) {
        return respond(HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed", ex.getMessage(), request);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return respond(HttpStatus.UNAUTHORIZED, "Unauthorized", "Authentication is required.", request);
    }

    /**
     * Anything unexpected (database or infrastructure down, a bug): 500 with a generic message, never
     * 401/403, so a temporary failure does not end the user's session.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        // Spring's own status-carrying exceptions (404 unknown path, 415, ResponseStatusException, ...).
        if (ex instanceof org.springframework.web.ErrorResponse springError) {
            HttpStatusCode status = springError.getStatusCode();
            HttpStatus resolved = HttpStatus.resolve(status.value());
            String detail = springError.getBody().getDetail();
            return respond(status, resolved != null ? resolved.getReasonPhrase() : "Error",
                    detail != null ? detail : "Request failed.", request, List.of());
        }
        log.error("Unhandled error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                "Something went wrong on our side. Please try again.", request);
    }
}
