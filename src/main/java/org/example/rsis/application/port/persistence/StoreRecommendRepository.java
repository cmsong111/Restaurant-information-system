package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.domain.store.StoreRecommendation;

import java.util.Optional;
import java.util.OptionalLong;

public interface StoreRecommendRepository {
    Optional<StoreRecommendation> pick(RecommendationCriteria criteria, long selection, OptionalLong excludedId);
}
