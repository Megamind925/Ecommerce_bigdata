package com.example.ecommerce.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ProductRequest(

        @NotBlank(
                message = "Tên sản phẩm không được để trống"
        )
        @Size(max = 255, message = "Tên sản phẩm không được quá 255 ký tự")
        String productName,

        @Positive(message = "Danh mục không hợp lệ")
        Long categoryId,

        @Size(max = 255, message = "Thương hiệu không được quá 255 ký tự")
        String brand,

        @NotNull(
                message = "Giá sản phẩm không được để trống"
        )
        @DecimalMin(
                value = "0.01",
                message = "Giá sản phẩm phải lớn hơn 0"
        )
        @Digits(integer = 36, fraction = 2, message = "Giá sản phẩm chỉ được có tối đa 2 chữ số thập phân")
        BigDecimal price,

        @NotNull(
                message = "Tồn kho không được để trống"
        )
        @Min(
                value = 0,
                message = "Tồn kho không được nhỏ hơn 0"
        )
        @Max(value = 2147483647, message = "Tồn kho vượt quá giới hạn cho phép")
        @Digits(integer = 10, fraction = 0, message = "Tồn kho phải là số nguyên")
        BigDecimal stockQuantity,

        @Size(max = 16000, message = "Mô tả không được quá 16000 ký tự")
        String description,

        @Size(max = 255, message = "Đường dẫn ảnh không được quá 255 ký tự")
        @Pattern(regexp = "^(?:https?://[^\\s]+|/(?!/)[^\\s]*)?$", flags = Pattern.Flag.CASE_INSENSITIVE,
                message = "Ảnh phải là đường dẫn bắt đầu bằng / hoặc URL http, https")
        String imageUrl,

        @Min(value = 0, message = "Tồn kho ban đầu không hợp lệ")
        @Max(value = 2147483647, message = "Tồn kho ban đầu vượt quá giới hạn cho phép")
        @Digits(integer = 10, fraction = 0, message = "Tồn kho ban đầu phải là số nguyên")
        BigDecimal expectedStockQuantity,

        @Positive(message = "Hãng không hợp lệ") Long brandId
) {
}
