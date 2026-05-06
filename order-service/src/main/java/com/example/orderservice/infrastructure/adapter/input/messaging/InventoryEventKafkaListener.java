package com.example.orderservice.infrastructure.adapter.input.messaging;

import com.example.orderservice.domain.model.OrderStatus;
import com.example.orderservice.application.port.input.UpdateOrderStatusUseCase;
import com.example.orderservice.infrastructure.adapter.input.messaging.dto.InventoryEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * ADAPTADOR DRIVING: Escucha eventos de inventario desde Kafka.
 *
 * En Hexagonal Architecture, este es un adaptador de ENTRADA (driving).
 * Recibe mensajes de Kafka y los traduce a llamadas al caso de uso
 * UpdateOrderStatusUseCase del dominio.
 *
 * FLUJO:
 *   Kafka [inventory-events] → InventoryEventKafkaListener → UpdateOrderStatusUseCase → Domain
 */
@Component
public class InventoryEventKafkaListener {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventKafkaListener.class);

    private final UpdateOrderStatusUseCase updateOrderStatusUseCase;
    private final ObjectMapper objectMapper;

    public InventoryEventKafkaListener(UpdateOrderStatusUseCase updateOrderStatusUseCase,
                                       ObjectMapper objectMapper) {
        this.updateOrderStatusUseCase = updateOrderStatusUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "inventory-events", groupId = "order-group")
    public void handleInventoryEvent(String message) {
        log.info("📨 Recibido evento de inventario: {}", message);

        try {
            InventoryEventMessage event = objectMapper.readValue(message, InventoryEventMessage.class);

            if ("RESERVED".equals(event.getStatus())) {
                updateOrderStatusUseCase.updateOrderStatus(event.getOrderId(), OrderStatus.CONFIRMED);
                log.info("✅ Pedido {} CONFIRMADO - Inventario reservado", event.getOrderId());
            } else {
                updateOrderStatusUseCase.updateOrderStatus(event.getOrderId(), OrderStatus.REJECTED);
                log.warn("❌ Pedido {} RECHAZADO - {}", event.getOrderId(), event.getMessage());
            }

        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("No se pudo deserializar el mensaje de inventory-events", e);
        }
    }
}

