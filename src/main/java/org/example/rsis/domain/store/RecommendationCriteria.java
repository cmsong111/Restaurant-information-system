package org.example.rsis.domain.store;

import java.util.EnumSet;
import java.util.Set;

public record RecommendationCriteria(Category category, Set<Certification> certifications) {
    public static final RecommendationCriteria ALL = new RecommendationCriteria(Category.ALL, Set.of());

    public RecommendationCriteria {
        certifications = Set.copyOf(certifications);
    }

    public RecommendationCriteria withCategory(Category value) {
        return new RecommendationCriteria(value, certifications);
    }

    public RecommendationCriteria toggle(Certification value) {
        var selected = EnumSet.noneOf(Certification.class);
        selected.addAll(certifications);
        if (!selected.remove(value)) {
            selected.add(value);
        }
        return new RecommendationCriteria(category, selected);
    }

    /** 추천 화면에서는 음료·주점과 기타를 한 필터에 표시한다. */
    public enum Category {
        ALL("전체"),
        KOREAN("한식", FoodType.KOREAN),
        CHINESE("중식", FoodType.CHINESE),
        JAPANESE("일식", FoodType.JAPANESE),
        WESTERN("양식", FoodType.WESTERN),
        FASTFOOD("패스트푸드", FoodType.FASTFOOD),
        SNACK("분식", FoodType.SNACK),
        DESSERT("디저트", FoodType.DESSERT),
        DRINK_AND_OTHER("음료 · 기타", FoodType.DRINK, FoodType.ETC);

        private final String label;
        private final Set<FoodType> foodTypes;

        Category(String label, FoodType... foodTypes) {
            this.label = label;
            this.foodTypes = Set.of(foodTypes);
        }

        public String label() {
            return label;
        }

        public Set<FoodType> foodTypes() {
            return foodTypes;
        }
    }
}
