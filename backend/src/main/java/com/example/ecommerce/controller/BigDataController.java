package com.example.ecommerce.controller;

import com.example.ecommerce.entity.*;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.BigDataAnalyticsService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/bigdata")
public class BigDataController {

    private final BigDataAnalyticsService service;
    private final AuthService authService;

    public BigDataController(BigDataAnalyticsService service, AuthService authService) {
        this.service = service;
        this.authService = authService;
    }

    @GetMapping("/overview")
    public BigDataOverview overview(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.getOverview();
    }

    @GetMapping("/events")
    public List<BigDataEventSummary> events(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.getEvents();
    }

    @GetMapping("/funnel")
    public BigDataFunnel funnel(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.getFunnel();
    }

    @GetMapping("/top-brands")
    public List<BigDataTopBrand> topBrands(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.getTopBrands();
    }

    @GetMapping("/top-categories")
    public List<BigDataTopCategory> topCategories(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.getTopCategories();
    }

    @GetMapping("/top-products")
    public List<BigDataTopProduct> topProducts(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return service.getTopProducts();
    }
}
