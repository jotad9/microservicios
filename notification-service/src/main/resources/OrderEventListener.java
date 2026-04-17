package com.example.notificationservice.kafka;

import com.example.notificationservice.event.OrderCreatedEvent;
import com.example.notificationservice.model.Notification;
import com.example.notificationservice.repository.NotificationRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * =============================================
 * CONSUMIDOR KAFKA: OrderEventListener
 * =============================================
 *
 * Escucha el topic "order-events" para enviar notificaciones
 * cuando se crea un nuevo pedido.
 *
 * NOTA: Este listener usa un groupId DIFERENTE al de inventory-service.
 * Con groupIds distintos, AMBOS servicios reciben TODOS los mensajes.
 */
@Component
public class OrderEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    private final NotificationRepository notificationRepository;
    private final ObjectMapper objectMapper;

    public OrderEventListener(NotificationRepository notificationRepository, ObjectMapper objectMapper) {
        this.notificationRepository = notificationRepository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "order-events", groupId = "notification-group")
    public void handleOrderCreatedEvent(String message) {
        log.info("📨 [order-events] Evento recibido: {}", message);

        try {
            OrderCreatedEvent event = objectMapper.readValue(message, OrderCreatedEvent.class);

            String subject = "🛒 Pedido recibido - " + event.getOrderId();
            String body = String.format(
                    "Hola! Tu pedido #%s ha sido recibido.\n" +
                    "Producto: %s | Cantidad: %d\n" +
                    "Estamos verificando el inventario...",
                    event.getOrderId(), event.getProductId(), event.getQuantity()
            );

            Notification notification = new Notification(
                    UUID.randomUUID().toString(),
                    "ORDER_CREATED",
                    event.getCustomerEmail(),
                    subject,
                    body
            );

            notificationRepository.save(notification);

            log.info("📧 EMAIL ENVIADO a {}: {}", event.getCustomerEmail(), subject);
            log.info("   Contenido: {}", body);

        } catch (JsonProcessingException e) {
            log.error("❌ Error al procesar evento de pedido: {}", e.getMessage());
        }
    }
}

