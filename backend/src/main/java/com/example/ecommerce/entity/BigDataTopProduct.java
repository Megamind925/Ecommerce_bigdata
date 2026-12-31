package com.example.ecommerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "bigdata_top_products")
public class BigDataTopProduct {

    @Id
    @Column(name = "product_id")
    private Long productId;

    private String brand;

    @Column(name = "category_code")
    private String categoryCode;

    private Long views;
    private Long carts;
    private Long purchases;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getProductId() {
        return productId;
    }

    public String getBrand() {
        return brand;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public Long getViews() {
        return views;
    }

    public Long getCarts() {
        return carts;
    }

    public Long getPurchases() {
        return purchases;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
