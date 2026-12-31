package com.example.ecommerce.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;

public record OrderItemRequest(

        @NotNull(message = "Mã sản phẩm không được để trống")
        @Positive(message = "Mã sản phẩm phải lớn hơn 0")
        Long productId,

        @NotNull(message = "Số lượng không được để trống")
        @Min(value = 1, message = "Số lượng phải từ 1 trở lên")
        Integer quantity,

        @NotNull(message = "Vui lòng cập nhật giá sản phẩm trong giỏ")
        @DecimalMin(value = "0.01", message = "Giá xác nhận phải lớn hơn 0")
        BigDecimal expectedUnitPrice
) {
}
