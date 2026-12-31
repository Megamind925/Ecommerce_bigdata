package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotNull;

public record ChangeUserActiveRequest(
        @NotNull(message = "Thiếu trạng thái tài khoản") Boolean active
) {}
