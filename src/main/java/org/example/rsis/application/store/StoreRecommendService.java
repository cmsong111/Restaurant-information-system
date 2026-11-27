package org.example.rsis.application.store;

import org.example.rsis.application.port.persistence.StoreRecommendRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.domain.store.StoreRecommendation;

import java.time.LocalDate;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.SplittableRandom;

/** 날짜와 조건별로 고정된 첫 추천을 조회한다. 다시 추천할 때는 직전 매장을 피한다. */
public final class StoreRecommendService {
    public record Query(LocalDate date, RecommendationCriteria criteria, int draw, OptionalLong excludedId) {
        public static Query first(LocalDate date, RecommendationCriteria criteria) {
            return new Query(date, criteria, 0, OptionalLong.empty());
        }

        public Query next(long currentStoreId) {
            return new Query(date, criteria, draw + 1, OptionalLong.of(currentStoreId));
        }
    }

    private final TransactionRunner transactions;
    private final StoreRecommendRepository stores;

    public StoreRecommendService(TransactionRunner transactions, StoreRecommendRepository stores) {
        this.transactions = transactions;
        this.stores = stores;
    }

    public Optional<StoreRecommendation> recommend(Query query) {
        var criteria = query.criteria();
        long certificationMask = 0;
        for (Certification certification : criteria.certifications()) {
            certificationMask |= 1L << certification.ordinal();
        }
        long seed = ((query.date().toEpochDay() * RecommendationCriteria.Category.values().length
                + criteria.category().ordinal()) << Certification.values().length) | certificationMask;
        long selection = new SplittableRandom(seed ^ Long.rotateLeft(query.draw(), 32)).nextLong();
        return transactions.readOnly(() -> {
            var picked = stores.pick(criteria, selection, query.excludedId());
            return query.excludedId().isPresent()
                    ? picked.or(() -> stores.pick(criteria, selection, OptionalLong.empty())) : picked;
        });
    }
}
