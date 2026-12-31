package com.example.ecommerce.dto;

import java.time.LocalDateTime;

public record ProductStatisticResponse(
        Long productId,
        String productName,
        Long viewCount,
        Long cartCount,
        Long purchaseCount,
        Long purchaseQuantity,
        LocalDateTime updatedAt
) {
}