package com.example.ecommerce.dto;

public record UserProfileResponse(
        Long userId,
        String fullName,
        String email,
        String phone,
        String address,
        String role
) {
}