package com.example.ecommerce.repository;

import com.example.ecommerce.entity.UserRecommendation;
import com.example.ecommerce.entity.UserRecommendationId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserRecommendationRepository
        extends JpaRepository<UserRecommendation, UserRecommendationId> {

    List<UserRecommendation> findTop20ByUserIdOrderByRankNoAsc(Long userId);
}
