package com.example.ecommerce.controller;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderResponse;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.OrderManagementService;
import com.example.ecommerce.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService orderService;
    private final OrderManagementService management;

    public OrderController(OrderService orderService, OrderManagementService management) {
        this.orderService = orderService;
        this.management = management;
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @RequestHeader(name = "Authorization", required = false)
            String authorizationHeader,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        OrderResponse response =
                orderService.createOrder(request, authorizationHeader, idempotencyKey);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping("/orders")
    public OrderPageResponse mine(@RequestHeader(name = "Authorization", required = false) String header,
            @RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return management.list(header, false, status, q, page, size);
    }
    @GetMapping("/admin/orders")
    public OrderPageResponse admin(@RequestHeader(name = "Authorization", required = false) String header,
            @RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return management.list(header, true, status, q, page, size);
    }
    @GetMapping("/orders/{id}")
    public OrderDetailResponse detail(@PathVariable Long id,
            @RequestHeader(name = "Authorization", required = false) String header) { return management.get(id, header); }
    @PatchMapping("/orders/{id}/status")
    public OrderDetailResponse change(@PathVariable Long id, @Valid @RequestBody ChangeOrderStatusRequest request,
            @RequestHeader(name = "Authorization", required = false) String header) { return management.change(id, request, header); }
}
