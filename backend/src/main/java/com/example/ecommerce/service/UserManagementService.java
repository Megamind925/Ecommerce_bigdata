package com.example.ecommerce.service;

import com.example.ecommerce.dto.ChangeUserActiveRequest;
import com.example.ecommerce.dto.UserPageResponse;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.AuthTokenRepository;
import com.example.ecommerce.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Service
public class UserManagementService {
    private final UserRepository users;
    private final AuthTokenRepository tokens;
    private final AuthService auth;

    public UserManagementService(UserRepository users, AuthTokenRepository tokens, AuthService auth) {
        this.users = users; this.tokens = tokens; this.auth = auth;
    }

    @Transactional(readOnly = true)
    public UserPageResponse list(String header, String query, String role, Boolean active, int page, int size) {
        requireAdmin(header);
        boolean knownRole = role.isBlank() || Arrays.stream(UserRole.values()).anyMatch(value -> value.name().equals(role));
        if (!knownRole || page < 0 || size < 1 || size > 100 || query.length() > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bộ lọc không hợp lệ");
        Specification<User> filters = (root, criteria, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (!role.isBlank()) conditions.add(builder.equal(root.get("role"), UserRole.valueOf(role)));
            if (active != null) conditions.add(builder.equal(root.get("active"), active));
            if (!query.isBlank()) {
                String term = "%" + query.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                conditions.add(builder.or(builder.like(builder.lower(root.get("fullName")), term, '\\'),
                        builder.like(builder.lower(root.get("email")), term, '\\'),
                        builder.like(root.get("phone"), term, '\\')));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        };
        Page<User> result = users.findAll(filters, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "userId")));
        return new UserPageResponse(result.stream().map(UserManagementService::summary).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public UserPageResponse.Summary changeActive(Long id, ChangeUserActiveRequest request, String header) {
        requireAdmin(header);
        User user = users.findById(id).orElseThrow(UserManagementService::missing);
        // Không khóa admin nào, kể cả chính mình, để hệ thống luôn còn người quản trị.
        if (!request.active() && user.getRole() == UserRole.ADMIN)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Không thể khóa tài khoản quản trị");
        if (users.updateActive(id, request.active()) != 1) throw missing();
        // Xóa phiên để khi mở khóa người dùng phải đăng nhập lại, token cũ không có hiệu lực trở lại.
        if (!request.active()) tokens.deleteAllSessions(id);
        return summary(users.findById(id).orElseThrow(UserManagementService::missing));
    }

    private void requireAdmin(String header) {
        if (auth.authenticate(header).getRole() != UserRole.ADMIN)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý người dùng");
    }
    private static UserPageResponse.Summary summary(User user) {
        return new UserPageResponse.Summary(user.getUserId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getRole().name(), user.isActive(), user.getCreatedAt());
    }
    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng");
    }
}
