package com.example.orderservice.infrastructure.adapter.output.messaging;

import com.example.orderservice.domain.model.Order;
import com.example.orderservice.application.port.output.OrderEventPublisherPort;
import com.example.orderservice.infrastructure.adapter.output.messaging.dto.OrderCreatedEventMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * ADAPTADOR DRIVEN: Publica eventos de pedido en Kafka.
 *
 * Implementa el puerto OrderEventPublisherPort del dominio.
 * Convierte la entidad Order de dominio al DTO de mensajería
 * y lo envía al topic de Kafka.
 */
@Component
public class OrderKafkaEventPublisher implements OrderEventPublisherPort {

    private static final Logger log = LoggerFactory.getLogger(OrderKafkaEventPublisher.class);
    private static final String TOPIC = "order-events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public OrderKafkaEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                    ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publishOrderCreated(Order order) {
        try {
            OrderCreatedEventMessage message = new OrderCreatedEventMessage(
                    order.getId(),
                    order.getProductId(),
                    order.getQuantity(),
                    order.getCustomerEmail(),
                    order.getCreatedAt()
            );

            String json = objectMapper.writeValueAsString(message);
            kafkaTemplate.send(TOPIC, order.getId(), json);

            log.info("✅ Evento enviado al topic '{}': orderId={}, productId={}, quantity={}",
                    TOPIC, order.getId(), order.getProductId(), order.getQuantity());

        } catch (JsonProcessingException e) {
            log.error("❌ Error al serializar el evento: {}", e.getMessage());
            throw new RuntimeException("Error al publicar evento en Kafka", e);
        }
    }
}

