package org.example.rsis.domain.store;

import java.util.Optional;

public record StoreRecommendation(StoreSummary store, Optional<String> representativeMenu) { }
