package com.example.ecommerce.service;

import com.example.ecommerce.dto.UserBehaviorEvent;
import com.example.ecommerce.entity.EventOutbox;
import com.example.ecommerce.repository.EventOutboxRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Service
public class EventOutboxService {
    private final JdbcTemplate jdbc;
    private final EventOutboxRepository outbox;
    public EventOutboxService(JdbcTemplate jdbc, EventOutboxRepository outbox) { this.jdbc = jdbc; this.outbox = outbox; }
    @Transactional
    public String enqueue(UserBehaviorEvent event) {
        String id = event.eventId() == null ? UUID.randomUUID().toString() : event.eventId();
        LocalDateTime time = LocalDateTime.parse(event.timestamp());
        jdbc.update("""
                INSERT INTO event_outbox (event_id,user_id,product_id,order_id,event_type,quantity,created_at,next_attempt_at,attempts)
                VALUES (?,?,?,?,?,?,?,?,0) ON DUPLICATE KEY UPDATE event_id=event_id
                """, id, event.userId(), event.productId(), event.orderId(), event.eventType(), event.quantity(), time, time);
        EventOutbox stored = outbox.findForUpdate(id).orElseThrow();
        if (!Objects.equals(stored.getUserId(), event.userId()) || !Objects.equals(stored.getProductId(), event.productId())
                || !Objects.equals(stored.getOrderId(), event.orderId()) || !stored.getEventType().equals(event.eventType())
                || !stored.getQuantity().equals(event.quantity()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã sự kiện đã được dùng cho dữ liệu khác");
        return id;
    }
}
