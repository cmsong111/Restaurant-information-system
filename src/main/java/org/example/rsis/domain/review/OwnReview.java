package org.example.rsis.domain.review;

/** 내 리뷰 화면에 표시할 음식점 문맥과 리뷰. */
public record OwnReview(long storeId, String storeName, Review review) { }
