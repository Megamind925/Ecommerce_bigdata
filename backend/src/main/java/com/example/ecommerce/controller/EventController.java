package com.example.ecommerce.controller;

import com.example.ecommerce.dto.EventRequest;
import com.example.ecommerce.dto.UserBehaviorEvent;
import com.example.ecommerce.service.EventOutboxService;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.repository.ProductRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventOutboxService outbox;
    private final AuthService auth;
    private final ProductRepository products;

    public EventController(EventOutboxService outbox, AuthService auth, ProductRepository products) {
        this.outbox = outbox; this.auth = auth; this.products = products;
    }

    @PostMapping
    public ResponseEntity<?> sendEvent(@Valid @RequestBody EventRequest request,
            @RequestHeader(name = "Authorization", required = false) String header) {

        Long userId = header == null ? null : auth.authenticate(header).getUserId();
        if (products.findByProductIdAndActiveTrue(request.productId()).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm đang bán");

        UserBehaviorEvent event = new UserBehaviorEvent(
                userId,
                request.productId(),
                request.eventType(),
                request.quantity(),
                LocalDateTime.now().toString(), request.eventId(), null
        );

        String eventId = outbox.enqueue(event);

        return ResponseEntity.accepted().body(
                Map.of("message", "Event accepted", "eventId", eventId)
        );
    }
}
