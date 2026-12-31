package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderPageResponse(List<Summary> content, int page, int size, long totalElements, int totalPages) {
    public record Summary(Long orderId, String customerName, String phone, BigDecimal totalAmount,
                          String orderStatus, LocalDateTime createdAt) {}
}
