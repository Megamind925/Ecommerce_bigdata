package com.example.ecommerce.repository;

import com.example.ecommerce.entity.RecommendationRun;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RecommendationRunRepository
        extends JpaRepository<RecommendationRun, Long> {

    Optional<RecommendationRun> findFirstByPipelineOrderByRunIdDesc(String pipeline);

    Optional<RecommendationRun> findFirstByPipelineAndStatusOrderByRunIdDesc(String pipeline, String status);

    List<RecommendationRun> findByPipelineOrderByRunIdDesc(String pipeline, Pageable page);

    List<RecommendationRun> findByPipelineAndStatusOrderByRunIdDesc(String pipeline, String status);
}
