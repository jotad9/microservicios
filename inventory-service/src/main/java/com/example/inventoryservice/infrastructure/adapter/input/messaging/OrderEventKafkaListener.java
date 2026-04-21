package com.example.inventoryservice.infrastructure.adapter.input.messaging;

import com.example.inventoryservice.domain.port.input.ProcessOrderUseCase;
import com.example.inventoryservice.infrastructure.adapter.input.messaging.dto.OrderCreatedEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * ADAPTADOR DRIVING: Escucha eventos de pedidos desde Kafka.
 * Traduce mensajes Kafka a llamadas al caso de uso ProcessOrderUseCase.
 */
@Component
public class OrderEventKafkaListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventKafkaListener.class);

    private final ProcessOrderUseCase processOrderUseCase;
    private final ObjectMapper objectMapper;

    public OrderEventKafkaListener(ProcessOrderUseCase processOrderUseCase,
                                   ObjectMapper objectMapper) {
        this.processOrderUseCase = processOrderUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "order-events", groupId = "inventory-group")
    public void handleOrderCreatedEvent(String message) {
        log.info("📨 Recibido evento de pedido: {}", message);

        try {
            OrderCreatedEventMessage event = objectMapper.readValue(message, OrderCreatedEventMessage.class);

            processOrderUseCase.processOrder(
                    event.getOrderId(),
                    event.getProductId(),
                    event.getQuantity()
            );

        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("No se pudo deserializar el mensaje de order-events", e);
        }
    }
}

