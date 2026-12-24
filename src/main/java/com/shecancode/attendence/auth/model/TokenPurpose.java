package com.shecancode.attendence.auth.model;

/** What a one-time emailed token may be used for. A token only works for its own purpose. */
public enum TokenPurpose {
    /** Invitation: activate the account and set the first password. */
    ACTIVATION,
    /** Forgotten password: set a new one. */
    PASSWORD_RESET
}
