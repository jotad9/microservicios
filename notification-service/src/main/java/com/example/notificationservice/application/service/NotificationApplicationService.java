package com.example.notificationservice.application.service;

import com.example.notificationservice.domain.model.Notification;
import com.example.notificationservice.domain.port.input.GetNotificationsUseCase;
import com.example.notificationservice.domain.port.input.NotifyInventoryResultUseCase;
import com.example.notificationservice.domain.port.input.NotifyOrderCreatedUseCase;
import com.example.notificationservice.domain.port.output.EmailSenderPort;
import com.example.notificationservice.domain.port.output.NotificationRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * SERVICIO DE APLICACIÓN: Orquesta los casos de uso de notificaciones.
 */
@Service
public class NotificationApplicationService
        implements NotifyOrderCreatedUseCase, NotifyInventoryResultUseCase, GetNotificationsUseCase {

    private static final Logger log = LoggerFactory.getLogger(NotificationApplicationService.class);

    private final NotificationRepositoryPort notificationRepository;
    private final EmailSenderPort emailSender;

    public NotificationApplicationService(NotificationRepositoryPort notificationRepository,
                                          EmailSenderPort emailSender) {
        this.notificationRepository = notificationRepository;
        this.emailSender = emailSender;
    }

    @Override
    public void notifyOrderCreated(String orderId, String productId, int quantity, String customerEmail) {
        String subject = "🛒 Pedido recibido - " + orderId;
        String body = String.format(
                "Hola! Tu pedido #%s ha sido recibido.\nProducto: %s | Cantidad: %d\nEstamos verificando el inventario...",
                orderId, productId, quantity
        );

        Notification notification = Notification.create("ORDER_CREATED", customerEmail, subject, body);
        notificationRepository.save(notification);
        emailSender.sendEmail(customerEmail, subject, body);
    }

    @Override
    public void notifyInventoryReserved(String orderId, String message, String customerEmail) {
        String subject = "✅ Pedido confirmado - " + orderId;
        String body = String.format(
                "¡Buenas noticias! Tu pedido #%s ha sido CONFIRMADO.\n%s\nEstamos preparando tu envío.",
                orderId, message
        );

        Notification notification = Notification.create("INVENTORY_RESERVED", customerEmail, subject, body);
        notificationRepository.save(notification);
        emailSender.sendEmail(customerEmail, subject, body);
    }

    @Override
    public void notifyInventoryFailed(String orderId, String reason, String customerEmail) {
        String subject = "❌ Pedido cancelado - " + orderId;
        String body = String.format(
                "Lo sentimos, tu pedido #%s no pudo ser procesado.\nMotivo: %s\nTe notificaremos cuando el producto esté disponible.",
                orderId, reason
        );

        Notification notification = Notification.create("INVENTORY_FAILED", customerEmail, subject, body);
        notificationRepository.save(notification);
        emailSender.sendEmail(customerEmail, subject, body);
    }

    @Override
    public List<Notification> findAll() {
        return notificationRepository.findAll();
    }

    @Override
    public int count() {
        return notificationRepository.count();
    }
}

