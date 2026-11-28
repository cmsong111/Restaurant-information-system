package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.settings.ApiCredential;

import java.time.Instant;

public interface ApiCredentialRepository {
    boolean hasValue(ApiCredential credential);
    void change(ApiCredential credential, String value, long updatedBy, Instant now);
}
