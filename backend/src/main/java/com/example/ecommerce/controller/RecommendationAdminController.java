package com.example.ecommerce.controller;

import com.example.ecommerce.dto.RecommendationStatusResponse;
import com.example.ecommerce.entity.BigDataSimilarProduct;
import com.example.ecommerce.entity.RecommendationRun;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.RecommendationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/*
 * Tab "Khuyến nghị" trên dashboard admin.
 */
@RestController
@RequestMapping("/api/bigdata/recommendations")
public class RecommendationAdminController {

    private static final Set<String> PIPELINES = Set.of("SHOP", "DATASET", "SCALE");

    private final RecommendationService service;
    private final AuthService authService;

    public RecommendationAdminController(RecommendationService service, AuthService authService) {
        this.service = service;
        this.authService = authService;
    }

    @GetMapping("/status")
    public RecommendationStatusResponse status(
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.status(LocalDateTime.now());
    }

    @GetMapping("/runs")
    public List<RecommendationRun> runs(
            @RequestParam(defaultValue = "SHOP") String pipeline,
            @RequestParam(defaultValue = "20") int limit,
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        if (!PIPELINES.contains(pipeline) || limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tham số lịch sử chạy không hợp lệ");
        }
        return service.runs(pipeline, limit);
    }

    @GetMapping("/evaluation")
    public ResponseEntity<RecommendationRun> evaluation(
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.evaluation()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/scale")
    public List<RecommendationRun> scale(
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.scale();
    }

    @GetMapping("/similar-samples")
    public List<BigDataSimilarProduct> similarSamples(
            @RequestHeader(name = "Authorization", required = false) String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.similarSamples();
    }
}
