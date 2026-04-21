package com.example.notificationservice.infrastructure.adapter.input.messaging;

import com.example.notificationservice.domain.port.input.NotifyOrderCreatedUseCase;
import com.example.notificationservice.infrastructure.adapter.input.messaging.dto.OrderCreatedEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * ADAPTADOR DRIVING: Escucha eventos de pedidos desde Kafka.
 */
@Component
public class OrderEventKafkaListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventKafkaListener.class);

    private final NotifyOrderCreatedUseCase notifyOrderCreatedUseCase;
    private final ObjectMapper objectMapper;

    public OrderEventKafkaListener(NotifyOrderCreatedUseCase notifyOrderCreatedUseCase,
                                   ObjectMapper objectMapper) {
        this.notifyOrderCreatedUseCase = notifyOrderCreatedUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "order-events", groupId = "notification-group")
    public void handleOrderCreatedEvent(String message) {
        log.info("📨 [order-events] Evento recibido: {}", message);

        try {
            OrderCreatedEventMessage event = objectMapper.readValue(message, OrderCreatedEventMessage.class);

            notifyOrderCreatedUseCase.notifyOrderCreated(
                    event.getOrderId(),
                    event.getProductId(),
                    event.getQuantity(),
                    event.getCustomerEmail()
            );

        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("No se pudo deserializar el mensaje de order-events", e);
        }
    }
}

