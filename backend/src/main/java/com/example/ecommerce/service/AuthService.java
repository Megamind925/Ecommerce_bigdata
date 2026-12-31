package com.example.ecommerce.service;

import com.example.ecommerce.dto.AuthResponse;
import com.example.ecommerce.dto.ChangePasswordRequest;
import com.example.ecommerce.dto.LoginRequest;
import com.example.ecommerce.dto.RegisterRequest;
import com.example.ecommerce.dto.UserProfileResponse;
import com.example.ecommerce.dto.UpdateProfileRequest;
import com.example.ecommerce.entity.AuthToken;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.AuthTokenRepository;
import com.example.ecommerce.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private static final int TOKEN_VALID_HOURS = 24;

    private final UserRepository userRepository;
    private final AuthTokenRepository authTokenRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            UserRepository userRepository,
            AuthTokenRepository authTokenRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.authTokenRepository = authTokenRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email đã được sử dụng"
            );
        }

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPasswordHash(
                passwordEncoder.encode(request.password())
        );
        user.setPhone(cleanNullable(request.phone()));
        user.setAddress(cleanNullable(request.address()));
        user.setRole(UserRole.CUSTOMER);
        user.setActive(true);

        User savedUser = userRepository.saveAndFlush(user);

        return createLoginSession(savedUser);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());

        User user = userRepository
                .findByEmailIgnoreCase(email)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Email hoặc mật khẩu không chính xác"
                        )
                );

        if (!user.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản đã bị khóa"
            );
        }

        String passwordHash = user.getPasswordHash();

        if (
                passwordHash == null
                        || passwordHash.isBlank()
                        || !passwordEncoder.matches(
                        request.password(),
                        passwordHash
                )
        ) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Email hoặc mật khẩu không chính xác"
            );
        }

        /*
         * Không kiểm tra role tại đây.
         * CUSTOMER và ADMIN đều được đăng nhập.
         */
        return createLoginSession(user);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(
            String authorizationHeader
    ) {
        User user = authenticate(authorizationHeader);

        return profile(user);
    }

    @Transactional
    public UserProfileResponse updateCurrentUser(UpdateProfileRequest request, String authorizationHeader) {
        Long userId = authenticate(authorizationHeader).getUserId();
        // Update only contact fields, preserving account credentials, role and status.
        int updated = userRepository.updateContactDetails(userId, request.fullName().trim(),
                cleanNullable(request.phone()), cleanNullable(request.address()));
        if (updated != 1) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không còn hoạt động");
        User user = userRepository.findById(userId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản"));
        return profile(user);
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request, String authorizationHeader) {
        User user = authenticate(authorizationHeader);
        String passwordHash = user.getPasswordHash();
        if (passwordHash == null || passwordHash.isBlank()
                || !passwordEncoder.matches(request.currentPassword(), passwordHash)) {
            throw new InvalidFieldException("currentPassword", "Mật khẩu hiện tại không chính xác");
        }
        if (request.newPassword().equals(request.currentPassword())) {
            throw new InvalidFieldException("newPassword", "Mật khẩu mới phải khác mật khẩu hiện tại");
        }
        int updated = userRepository.updatePasswordHash(user.getUserId(), passwordEncoder.encode(request.newPassword()));
        if (updated != 1) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không còn hoạt động");
        // Đổi vì lộ mật khẩu thì các token cũ phải hết hiệu lực; thiết bị đang dùng giữ nguyên phiên.
        authTokenRepository.deleteOtherSessions(user.getUserId(), extractBearerToken(authorizationHeader));
    }

    private static UserProfileResponse profile(User user) {
        return new UserProfileResponse(
                user.getUserId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getAddress(),
                user.getRole().name()
        );
    }

    @Transactional
    public void logout(String authorizationHeader) {
        String token = extractBearerToken(
                authorizationHeader
        );

        authTokenRepository
                .findByToken(token)
                .ifPresent(authTokenRepository::delete);
    }

    @Transactional(readOnly = true)
    public User authenticate(
            String authorizationHeader
    ) {
        String token = extractBearerToken(
                authorizationHeader
        );

        AuthToken authToken = authTokenRepository
                .findByToken(token)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Token đăng nhập không hợp lệ"
                        )
                );

        if (
                authToken.getExpiresAt() == null
                        || authToken.getExpiresAt()
                        .isBefore(LocalDateTime.now())
        ) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Phiên đăng nhập đã hết hạn"
            );
        }

        User user = authToken.getUser();

        if (user == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Không tìm thấy người dùng của phiên đăng nhập"
            );
        }

        if (!user.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản đã bị khóa"
            );
        }

        return user;
    }

    @Transactional(readOnly = true)
    public void requireAdmin(String authorizationHeader) {
        User user = authenticate(authorizationHeader);

        if (user.getRole() != UserRole.ADMIN) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Bạn không có quyền truy cập thống kê quản trị"
            );
        }
    }

    private AuthResponse createLoginSession(User user) {
        AuthToken authToken = new AuthToken();

        authToken.setToken(
                UUID.randomUUID().toString()
                        + UUID.randomUUID()
                        .toString()
                        .replace("-", "")
        );

        authToken.setUser(user);

        authToken.setExpiresAt(
                LocalDateTime.now()
                        .plusHours(TOKEN_VALID_HOURS)
        );

        AuthToken savedToken =
                authTokenRepository.saveAndFlush(authToken);

        return new AuthResponse(
                user.getUserId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().name(),
                savedToken.getToken(),
                savedToken.getExpiresAt(),
                user.getPhone(),
                user.getAddress()
        );
    }

    private String extractBearerToken(
            String authorizationHeader
    ) {
        if (
                authorizationHeader == null
                        || !authorizationHeader
                        .startsWith("Bearer ")
        ) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Thiếu token đăng nhập"
            );
        }

        String token = authorizationHeader
                .substring(7)
                .trim();

        if (token.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Token đăng nhập không hợp lệ"
            );
        }

        return token;
    }

    private String normalizeEmail(String email) {
        return email
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private String cleanNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}
