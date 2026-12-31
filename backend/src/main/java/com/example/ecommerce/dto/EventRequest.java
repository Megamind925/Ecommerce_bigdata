package com.example.ecommerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.*;

@JsonIgnoreProperties("userId")
public record EventRequest(
        @NotNull @Positive Long productId,
        @NotBlank @Pattern(regexp = "VIEW|ADD_TO_CART|REMOVE_FROM_CART", message = "Chỉ chấp nhận sự kiện xem, thêm vào giỏ hoặc xóa khỏi giỏ") String eventType,
        @NotNull @Min(1) Integer quantity,
        @Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}", message = "Mã sự kiện không hợp lệ") String eventId
) {
}
