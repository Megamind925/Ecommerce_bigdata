package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotBlank;

public record ChangeOrderStatusRequest(
        @NotBlank(message = "Thiếu trạng thái mới") String status,
        @NotBlank(message = "Thiếu trạng thái hiện tại") String expectedStatus
) {}
