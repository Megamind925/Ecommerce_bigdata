package com.example.ecommerce.dto;

import jakarta.validation.constraints.*;

public record CatalogRequest(
        @NotBlank(message = "Vui lòng nhập tên") @Size(max = 120, message = "Tên tối đa 120 ký tự") String name,
        @Pattern(regexp = "grid|phone|laptop|tv|washer|fridge|box", message = "Biểu tượng không hợp lệ") String icon,
        @NotNull(message = "Vui lòng chọn trạng thái") Boolean active,
        Long expectedVersion
) {}
