package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "bigdata_overview")
public class BigDataOverview {

    @Id
    private Integer id;

    @Column(name = "total_events")
    private Long totalEvents;

    @Column(name = "unique_users")
    private Long uniqueUsers;

    @Column(name = "unique_products")
    private Long uniqueProducts;

    @Column(name = "unique_categories")
    private Long uniqueCategories;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Long getTotalEvents() {
        return totalEvents;
    }

    public void setTotalEvents(Long totalEvents) {
        this.totalEvents = totalEvents;
    }

    public Long getUniqueUsers() {
        return uniqueUsers;
    }

    public void setUniqueUsers(Long uniqueUsers) {
        this.uniqueUsers = uniqueUsers;
    }

    public Long getUniqueProducts() {
        return uniqueProducts;
    }

    public void setUniqueProducts(Long uniqueProducts) {
        this.uniqueProducts = uniqueProducts;
    }

    public Long getUniqueCategories() {
        return uniqueCategories;
    }

    public void setUniqueCategories(Long uniqueCategories) {
        this.uniqueCategories = uniqueCategories;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}