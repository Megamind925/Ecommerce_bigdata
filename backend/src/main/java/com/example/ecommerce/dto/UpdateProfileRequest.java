package com.example.ecommerce.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties({"userId", "email", "role", "active", "password", "passwordHash"})
public record UpdateProfileRequest(
        @NotBlank(message = "Vui lòng nhập họ và tên")
        @Size(max = 255, message = "Họ tên tối đa 255 ký tự") String fullName,
        @Size(max = 30, message = "Số điện thoại tối đa 30 ký tự")
        @Pattern(regexp = "^(?:\\s*|\\s*\\+?[0-9][0-9 ()\\-.]{4,28}[0-9]\\s*)$",
                message = "Số điện thoại không hợp lệ, vui lòng nhập từ 6 đến 30 ký tự gồm số và dấu +, (), -, khoảng trắng") String phone,
        @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự") String address
) {}
