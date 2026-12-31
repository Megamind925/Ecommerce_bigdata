package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/*
 * "Gợi ý cho bạn" do Spark (recommend_shop.py) tính sẵn và công bố bằng snapshot.
 */
@Entity
@Table(name = "user_recommendations")
@IdClass(UserRecommendationId.class)
public class UserRecommendation {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "rank_no")
    private Integer rankNo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "score")
    private Double score;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Integer getRankNo() { return rankNo; }
    public void setRankNo(Integer rankNo) { this.rankNo = rankNo; }
    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
}
