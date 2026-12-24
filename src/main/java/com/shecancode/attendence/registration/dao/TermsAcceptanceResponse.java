package com.shecancode.attendence.registration.dao;

import com.shecancode.attendence.registration.Model.TermsAcceptance;

import java.time.Instant;

public record TermsAcceptanceResponse(String version, String signedName, Instant signedAt) {

    public static TermsAcceptanceResponse of(TermsAcceptance t) {
        return t == null ? null : new TermsAcceptanceResponse(t.getVersion(), t.getSignedName(), t.getSignedAt());
    }
}
