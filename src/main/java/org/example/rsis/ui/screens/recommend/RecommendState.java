package org.example.rsis.ui.screens.recommend;

import org.example.rsis.application.store.StoreRecommendService.Query;
import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.domain.store.StoreRecommendation;

import java.time.LocalDate;
import java.util.Optional;

public record RecommendState(Query query, Phase phase, Optional<StoreRecommendation> recommendation) {
    public enum Phase { IDLE, LOADING, READY, EMPTY, ERROR }

    public static RecommendState initial(LocalDate date) {
        return new RecommendState(Query.first(date, RecommendationCriteria.ALL), Phase.IDLE, Optional.empty());
    }

    RecommendState loading(Query next) {
        return new RecommendState(next, Phase.LOADING, recommendation);
    }

    RecommendState loaded(Optional<StoreRecommendation> result) {
        return new RecommendState(query, result.isPresent() ? Phase.READY : Phase.EMPTY, result);
    }

    RecommendState failed() {
        return new RecommendState(query, Phase.ERROR, recommendation);
    }

    RecommendState cancelled() {
        return phase == Phase.LOADING ? new RecommendState(query, Phase.IDLE, recommendation) : this;
    }
}
