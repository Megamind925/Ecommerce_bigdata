package com.example.ecommerce.dto;

import java.time.LocalDateTime;
import java.util.List;

/*
 * generatedAt: thời điểm Spark tính gợi ý cho user; null khi chỉ có phần dự phòng.
 */
public record RecommendationResponse(
        LocalDateTime generatedAt,
        List<RecommendedProductResponse> items
) {
}
