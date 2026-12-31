package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "bigdata_funnel")
public class BigDataFunnel {

    @Id
    @Column(name = "id")
    private Integer id;

    @Column(name = "views")
    private Long views;

    @Column(name = "carts")
    private Long carts;

    @Column(name = "purchases")
    private Long purchases;

    @Column(name = "view_to_cart_rate")
    private Double viewToCartRate;

    @Column(name = "cart_to_purchase_rate")
    private Double cartToPurchaseRate;

    @Column(name = "view_to_purchase_rate")
    private Double viewToPurchaseRate;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public BigDataFunnel() {
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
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

    public Double getViewToCartRate() {
        return viewToCartRate;
    }

    public void setViewToCartRate(Double viewToCartRate) {
        this.viewToCartRate = viewToCartRate;
    }

    public Double getCartToPurchaseRate() {
        return cartToPurchaseRate;
    }

    public void setCartToPurchaseRate(Double cartToPurchaseRate) {
        this.cartToPurchaseRate = cartToPurchaseRate;
    }

    public Double getViewToPurchaseRate() {
        return viewToPurchaseRate;
    }

    public void setViewToPurchaseRate(Double viewToPurchaseRate) {
        this.viewToPurchaseRate = viewToPurchaseRate;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}