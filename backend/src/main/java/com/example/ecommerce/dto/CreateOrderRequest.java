package com.example.ecommerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@JsonIgnoreProperties("userId")
public record CreateOrderRequest(

        @NotBlank(message = "Tên khách hàng không được để trống")
        @Size(max = 255, message = "Tên khách hàng tối đa 255 ký tự")
        String customerName,

        @NotBlank(message = "Số điện thoại không được để trống")
        @Size(max = 255, message = "Số điện thoại tối đa 255 ký tự")
        String phone,

        @NotBlank(message = "Địa chỉ nhận hàng không được để trống")
        @Size(max = 255, message = "Địa chỉ nhận hàng tối đa 255 ký tự")
        String shippingAddress,

        @NotEmpty(message = "Đơn hàng phải có ít nhất một sản phẩm")
        List<@NotNull(message = "Sản phẩm trong đơn hàng không được để trống") @Valid OrderItemRequest> items
) {
}
