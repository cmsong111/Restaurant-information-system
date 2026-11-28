package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.ApiCredentialRepository;
import org.example.rsis.domain.settings.ApiCredential;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.SysPropEntity;

import java.time.Instant;

public final class JpaApiCredentialRepository implements ApiCredentialRepository {
    private final JpaTransactionRunner transactions;

    public JpaApiCredentialRepository(JpaTransactionRunner transactions) {
        this.transactions = transactions;
    }

    @Override
    public boolean hasValue(ApiCredential credential) {
        var property = find(credential);
        return property != null && property.getPropValue() != null && !property.getPropValue().isBlank();
    }

    @Override
    public void change(ApiCredential credential, String value, long updatedBy, Instant now) {
        var property = find(credential);
        if (property != null) {
            property.changeCredential(credential, value, updatedBy, now);
        } else if (value != null) {
            transactions.currentEntityManager().persist(new SysPropEntity(credential, value, updatedBy, now));
        }
    }

    private SysPropEntity find(ApiCredential credential) {
        return transactions.currentEntityManager().find(SysPropEntity.class, credential.property());
    }
}
