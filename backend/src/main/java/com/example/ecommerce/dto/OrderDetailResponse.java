package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderDetailResponse(Long orderId, Long userId, String customerName, String phone,
        String shippingAddress, BigDecimal totalAmount, String orderStatus, String paymentMethod,
        LocalDateTime createdAt, List<Item> items) {
    public record Item(Long productId, String productName, String imageUrl,
                       Integer quantity, BigDecimal unitPrice, BigDecimal subtotal) {}
}
