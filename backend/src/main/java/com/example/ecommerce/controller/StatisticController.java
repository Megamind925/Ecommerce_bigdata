package com.example.ecommerce.controller;

import com.example.ecommerce.dto.ProductStatisticResponse;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.ProductStatisticService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/statistics")
public class StatisticController {

    private final ProductStatisticService statisticService;
    private final AuthService authService;

    public StatisticController(
            ProductStatisticService statisticService,
            AuthService authService
    ) {
        this.statisticService = statisticService;
        this.authService = authService;
    }

    @GetMapping("/products")
    public List<ProductStatisticResponse> getProductStatistics(
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader
    ) {
        authService.requireAdmin(authorizationHeader);
        return statisticService.getProductStatistics();
    }
}
