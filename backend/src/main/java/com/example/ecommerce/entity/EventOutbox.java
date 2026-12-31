package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "event_outbox", indexes = @Index(name = "idx_outbox_ready", columnList = "published_at,next_attempt_at,created_at"))
public class EventOutbox {
    @Id @Column(name = "event_id", length = 36)
    private String eventId;
    @Column(name = "user_id") private Long userId;
    @Column(name = "product_id", nullable = false) private Long productId;
    @Column(name = "order_id") private Long orderId;
    @Column(name = "event_type", nullable = false, length = 24) private String eventType;
    @Column(nullable = false) private Integer quantity;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "published_at") private LocalDateTime publishedAt;
    @Column(name = "next_attempt_at", nullable = false) private LocalDateTime nextAttemptAt;
    @Column(nullable = false) private int attempts;

    public String getEventId() { return eventId; }
    public Long getUserId() { return userId; }
    public Long getProductId() { return productId; }
    public Long getOrderId() { return orderId; }
    public String getEventType() { return eventType; }
    public Integer getQuantity() { return quantity; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getPublishedAt() { return publishedAt; }
    public LocalDateTime getNextAttemptAt() { return nextAttemptAt; }
    public int getAttempts() { return attempts; }
    public void published() { publishedAt = LocalDateTime.now(); }
    public void retryLater() {
        attempts = Math.min(attempts + 1, 1000000);
        nextAttemptAt = LocalDateTime.now().plusSeconds(Math.min(60, 1L << Math.min(attempts, 6)));
    }
}
