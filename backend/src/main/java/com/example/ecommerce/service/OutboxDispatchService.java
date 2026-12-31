package com.example.ecommerce.service;

import com.example.ecommerce.dto.UserBehaviorEvent;
import com.example.ecommerce.entity.EventOutbox;
import com.example.ecommerce.repository.EventOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Service
public class OutboxDispatchService {
    private static final Logger log = LoggerFactory.getLogger(OutboxDispatchService.class);
    private final EventOutboxRepository outbox;
    private final KafkaEventProducer producer;
    public OutboxDispatchService(EventOutboxRepository outbox, KafkaEventProducer producer) {
        this.outbox = outbox; this.producer = producer;
    }
    @Transactional
    public boolean dispatch(String id) {
        EventOutbox event = outbox.findForUpdate(id).orElse(null);
        if (event == null || event.getPublishedAt() != null || event.getNextAttemptAt().isAfter(LocalDateTime.now())) return true;
        try {
            producer.sendEvent(new UserBehaviorEvent(event.getUserId(), event.getProductId(), event.getEventType(),
                    event.getQuantity(), event.getCreatedAt().toString(), event.getEventId(), event.getOrderId()))
                    .get(5, TimeUnit.SECONDS);
            event.published();
            return true;
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            event.retryLater();
            log.warn("Kafka publish deferred for event {} (attempt {})", id, event.getAttempts());
            return false;
        }
    }
}
