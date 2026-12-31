package com.example.ecommerce.service;

import com.example.ecommerce.repository.EventOutboxRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;

@Component
@ConditionalOnProperty(name = "app.events.publisher-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {
    private final EventOutboxRepository outbox;
    private final OutboxDispatchService dispatcher;
    public OutboxPublisher(EventOutboxRepository outbox, OutboxDispatchService dispatcher) {
        this.outbox = outbox; this.dispatcher = dispatcher;
    }
    @Scheduled(fixedDelayString = "${app.events.publish-delay-ms:1000}", initialDelay = 5000)
    public void publish() {
        for (String id : outbox.readyIds(LocalDateTime.now(), PageRequest.of(0, 20)))
            if (!dispatcher.dispatch(id)) break;
    }
}
