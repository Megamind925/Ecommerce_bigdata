package com.example.ecommerce.dto;

import java.time.LocalDateTime;

/*
 * Trạng thái huấn luyện của pipeline SHOP cho dashboard admin.
 * stale = chưa từng thành công hoặc lần thành công cuối quá RECOMMEND_STALE_MINUTES.
 */
public record RecommendationStatusResponse(
        LocalDateTime lastSuccessAt,
        String lastStatus,
        String lastError,
        boolean stale
) {
}
