package com.example.ecommerce.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "checkout_requests")
public class CheckoutRequest {
    @Id @Column(name = "request_key", length = 150)
    private String requestKey;
    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;
    @Column(name = "order_id")
    private Long orderId;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public String getPayloadHash() { return payloadHash; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long id) { orderId = id; }
}
