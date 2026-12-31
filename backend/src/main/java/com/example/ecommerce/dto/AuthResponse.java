package com.example.ecommerce.dto;

import java.time.LocalDateTime;

public record AuthResponse(
        Long userId,
        String fullName,
        String email,
        String role,
        String token,
        LocalDateTime expiresAt,
        String phone,
        String address
) {
}
