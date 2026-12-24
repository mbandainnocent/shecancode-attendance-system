package com.shecancode.attendence.Attendence.Exception;

/**
 * The register was changed by someone else since the caller read it (the revision or ETag they
 * sent no longer matches). Answered with 412 Precondition Failed: reload and re-apply.
 */
public class RegisterChangedException extends RuntimeException {

    private final long currentRevision;

    public RegisterChangedException(String message, long currentRevision) {
        super(message);
        this.currentRevision = currentRevision;
    }

    public long getCurrentRevision() {
        return currentRevision;
    }
}
