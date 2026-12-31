package com.example.ecommerce.repository;

import com.example.ecommerce.entity.ProductRecommendation;
import com.example.ecommerce.entity.ProductRecommendationId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductRecommendationRepository
        extends JpaRepository<ProductRecommendation, ProductRecommendationId> {

    List<ProductRecommendation> findTop20ByProductIdOrderByRankNoAsc(Long productId);
}
