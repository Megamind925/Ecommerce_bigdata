package com.example.ecommerce.dto;

public record UserBehaviorEvent(
        Long userId,
        Long productId,
        String eventType,
        Integer quantity,
        String timestamp,
        String eventId,
        Long orderId
) {
}
