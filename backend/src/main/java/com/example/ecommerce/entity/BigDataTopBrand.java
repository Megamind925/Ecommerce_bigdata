package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "bigdata_top_brands")
public class BigDataTopBrand {

    @Id
    private String brand;

    private Long views;
    private Long carts;
    private Long purchases;

    @Column(name = "purchase_revenue")
    private Double purchaseRevenue;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public Long getViews() {
        return views;
    }

    public void setViews(Long views) {
        this.views = views;
    }

    public Long getCarts() {
        return carts;
    }

    public void setCarts(Long carts) {
        this.carts = carts;
    }

    public Long getPurchases() {
        return purchases;
    }

    public void setPurchases(Long purchases) {
        this.purchases = purchases;
    }

    public Double getPurchaseRevenue() {
        return purchaseRevenue;
    }

    public void setPurchaseRevenue(Double purchaseRevenue) {
        this.purchaseRevenue = purchaseRevenue;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}