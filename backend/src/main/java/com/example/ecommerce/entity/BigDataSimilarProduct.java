package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/*
 * Mẫu sản phẩm tương tự trên dataset 2019-Oct (chỉ để hiển thị trên dashboard).
 * Dataset không có tên sản phẩm nên lưu kèm hãng và danh mục của cả hai sản phẩm.
 */
@Entity
@Table(name = "bigdata_similar_products")
@IdClass(BigDataSimilarProductId.class)
public class BigDataSimilarProduct {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Id
    @Column(name = "rank_no")
    private Integer rankNo;

    @Column(name = "similar_product_id")
    private Long similarProductId;

    @Column(name = "score")
    private Double score;

    @Column(name = "product_brand")
    private String productBrand;

    @Column(name = "product_category")
    private String productCategory;

    @Column(name = "similar_brand")
    private String similarBrand;

    @Column(name = "similar_category")
    private String similarCategory;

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
    public String getProductBrand() { return productBrand; }
    public void setProductBrand(String productBrand) { this.productBrand = productBrand; }
    public String getProductCategory() { return productCategory; }
    public void setProductCategory(String productCategory) { this.productCategory = productCategory; }
    public String getSimilarBrand() { return similarBrand; }
    public void setSimilarBrand(String similarBrand) { this.similarBrand = similarBrand; }
    public String getSimilarCategory() { return similarCategory; }
    public void setSimilarCategory(String similarCategory) { this.similarCategory = similarCategory; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
}
