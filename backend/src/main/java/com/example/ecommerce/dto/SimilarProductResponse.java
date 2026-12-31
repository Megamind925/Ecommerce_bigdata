package com.example.ecommerce.dto;

import java.math.BigDecimal;

public record SimilarProductResponse(
        Long productId,
        String productName,
        Long categoryId,
        String brand,
        BigDecimal price,
        Integer stockQuantity,
        String description,
        String imageUrl,
        Integer similarityScore,
        // ALS (từ hành vi người dùng) | RULE (cùng danh mục, hãng, giá gần nhau)
        String source
) {
}