package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/*
 * "Sản phẩm tương tự" tính từ vector sản phẩm của ALS (cosine, 0..1).
 */
@Entity
@Table(name = "product_recommendations")
@IdClass(ProductRecommendationId.class)
public class ProductRecommendation {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Id
    @Column(name = "rank_no")
    private Integer rankNo;

    @Column(name = "similar_product_id", nullable = false)
    private Long similarProductId;

    @Column(name = "score")
    private Double score;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public Integer getRankNo() { return rankNo; }
    public void setRankNo(Integer rankNo) { this.rankNo = rankNo; }
    public Long getSimilarProductId() { return similarProductId; }
    public void setSimilarProductId(Long similarProductId) { this.similarProductId = similarProductId; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
}
