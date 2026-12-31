package com.example.ecommerce.dto;

import java.math.BigDecimal;

/*
 * Một sản phẩm gợi ý; đủ trường để frontend dùng lại ProductCard.
 * source: ALS (từ mô hình) | POPULAR (sản phẩm nổi bật dùng làm dự phòng).
 */
public record RecommendedProductResponse(
        Long productId,
        String productName,
        Long categoryId,
        String brand,
        BigDecimal price,
        Integer stockQuantity,
        String description,
        String imageUrl,
        String source,
        Double score
) {
}
