package com.example.ecommerce.dto;

import java.time.LocalDateTime;
import java.util.List;

public record UserPageResponse(List<Summary> content, int page, int size, long totalElements, int totalPages) {
    public record Summary(Long userId, String fullName, String email, String phone, String role,
                          boolean active, LocalDateTime createdAt) {}
}
