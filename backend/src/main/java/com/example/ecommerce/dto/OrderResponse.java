package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderResponse(
        Long orderId,
        Long userId,
        BigDecimal totalAmount,
        String orderStatus,
        LocalDateTime createdAt
) {
}