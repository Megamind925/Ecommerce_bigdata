package com.example.ecommerce.controller;

import com.example.ecommerce.dto.RecommendationResponse;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.RecommendationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.Set;

@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {

    static final int MAX_LIMIT = 20;
    static final int MAX_EXCLUDE = 50;

    private final RecommendationService recommendations;
    private final AuthService authService;

    public RecommendationController(RecommendationService recommendations, AuthService authService) {
        this.recommendations = recommendations;
        this.authService = authService;
    }

    /*
     * Gợi ý cho khách đã đăng nhập.
     * exclude: ID sản phẩm đang trong giỏ (giỏ hàng chỉ lưu ở trình duyệt).
     */
    @GetMapping("/me")
    public RecommendationResponse mine(
            @RequestParam(defaultValue = "8") int limit,
            @RequestParam(required = false) String exclude,
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        Long userId = authService.authenticate(authorizationHeader).getUserId();
        if (limit < 1 || limit > MAX_LIMIT) throw badRequest();
        return recommendations.forUser(userId, limit, parseExclude(exclude));
    }

    static Set<Long> parseExclude(String exclude) {
        Set<Long> ids = new LinkedHashSet<>();
        if (exclude == null || exclude.isBlank()) return ids;
        for (String part : exclude.split(",", -1)) {
            long id;
            try {
                id = Long.parseLong(part.trim());
            } catch (NumberFormatException error) {
                throw badRequest();
            }
            if (id <= 0) throw badRequest();
            if (ids.size() < MAX_EXCLUDE) ids.add(id);
        }
        return ids;
    }

    private static ResponseStatusException badRequest() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số gợi ý không hợp lệ");
    }
}
