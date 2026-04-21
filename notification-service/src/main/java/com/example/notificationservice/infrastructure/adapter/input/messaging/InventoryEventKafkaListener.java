package com.example.notificationservice.infrastructure.adapter.input.messaging;

import com.example.notificationservice.domain.port.input.NotifyInventoryResultUseCase;
import com.example.notificationservice.infrastructure.adapter.input.messaging.dto.InventoryEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * ADAPTADOR DRIVING: Escucha eventos de inventario desde Kafka.
 */
@Component
public class InventoryEventKafkaListener {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventKafkaListener.class);

    private final NotifyInventoryResultUseCase notifyInventoryResultUseCase;
    private final ObjectMapper objectMapper;

    public InventoryEventKafkaListener(NotifyInventoryResultUseCase notifyInventoryResultUseCase,
                                       ObjectMapper objectMapper) {
        this.notifyInventoryResultUseCase = notifyInventoryResultUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "inventory-events", groupId = "notification-group")
    public void handleInventoryEvent(String message) {
        log.info("📨 [inventory-events] Evento recibido: {}", message);

        try {
            InventoryEventMessage event = objectMapper.readValue(message, InventoryEventMessage.class);

            if ("RESERVED".equals(event.getStatus())) {
                notifyInventoryResultUseCase.notifyInventoryReserved(
                        event.getOrderId(),
                        event.getMessage(),
                        "cliente@email.com" // En producción vendría del evento
                );
            } else {
                notifyInventoryResultUseCase.notifyInventoryFailed(
                        event.getOrderId(),
                        event.getMessage(),
                        "cliente@email.com"
                );
            }

        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("No se pudo deserializar el mensaje de inventory-events", e);
        }
    }
}

