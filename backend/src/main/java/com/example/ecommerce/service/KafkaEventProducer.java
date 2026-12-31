package com.example.ecommerce.service;

import com.example.ecommerce.dto.UserBehaviorEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.kafka.support.SendResult;
import java.util.concurrent.CompletableFuture;

@Service
public class KafkaEventProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${app.kafka.topic.ecommerce-events}")
    private String topic;

    public KafkaEventProducer(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public CompletableFuture<SendResult<String, Object>> sendEvent(UserBehaviorEvent event) {

        String key = event.userId() != null
                ? event.userId().toString()
                : "anonymous";

        return kafkaTemplate.send(topic, key, event);
    }
}
