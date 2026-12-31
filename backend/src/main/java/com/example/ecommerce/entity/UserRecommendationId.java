package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Objects;

public class UserRecommendationId implements Serializable {

    private Long userId;
    private Integer rankNo;

    public UserRecommendationId() {
    }

    public UserRecommendationId(Long userId, Integer rankNo) {
        this.userId = userId;
        this.rankNo = rankNo;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UserRecommendationId id
                && Objects.equals(userId, id.userId)
                && Objects.equals(rankNo, id.rankNo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, rankNo);
    }
}
