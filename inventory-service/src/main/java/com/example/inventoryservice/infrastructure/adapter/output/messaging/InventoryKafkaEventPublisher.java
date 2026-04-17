package com.example.inventoryservice.infrastructure.adapter.output.messaging;

import com.example.inventoryservice.domain.model.ReservationResult;
import com.example.inventoryservice.domain.port.output.InventoryEventPublisherPort;
import com.example.inventoryservice.infrastructure.adapter.output.messaging.dto.InventoryEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * ADAPTADOR DRIVEN: Publica eventos de inventario en Kafka.
 * Implementa el puerto InventoryEventPublisherPort.
 */
@Component
public class InventoryKafkaEventPublisher implements InventoryEventPublisherPort {

    private static final Logger log = LoggerFactory.getLogger(InventoryKafkaEventPublisher.class);
    private static final String TOPIC = "inventory-events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public InventoryKafkaEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                        ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publishInventoryResult(ReservationResult result) {
        try {
            InventoryEventMessage message = new InventoryEventMessage(
                    result.getOrderId(),
                    result.getProductId(),
                    result.getStatus().name(),
                    result.getMessage(),
                    LocalDateTime.now()
            );

            String json = objectMapper.writeValueAsString(message);
            kafkaTemplate.send(TOPIC, result.getOrderId(), json);
            log.info("✅ Evento de inventario enviado al topic '{}': orderId={}, status={}",
                    TOPIC, result.getOrderId(), result.getStatus());
        } catch (JsonProcessingException e) {
            log.error("❌ Error al serializar evento de inventario: {}", e.getMessage());
        }
    }
}

