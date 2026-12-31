package com.example.ecommerce.dto;

import java.math.BigDecimal;

public record FeaturedProductResponse(
        Long productId,
        String productName,
        Long categoryId,
        String brand,
        BigDecimal price,
        Integer stockQuantity,
        String description,
        String imageUrl,

        Long viewCount,
        Long cartCount,
        Long purchaseCount,
        Long purchaseQuantity,

        Long score
) {
}