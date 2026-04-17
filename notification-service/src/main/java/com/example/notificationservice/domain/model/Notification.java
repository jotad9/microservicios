package com.example.notificationservice.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ENTIDAD DE DOMINIO: Notification
 *
 * Representa una notificación generada por el sistema.
 * NO depende de ningún framework.
 */
public class Notification {

    private final String id;
    private final String type;
    private final String recipient;
    private final String subject;
    private final String message;
    private final LocalDateTime sentAt;

    private Notification(String id, String type, String recipient, String subject,
                         String message, LocalDateTime sentAt) {
        this.id = id;
        this.type = type;
        this.recipient = recipient;
        this.subject = subject;
        this.message = message;
        this.sentAt = sentAt;
    }

    /**
     * Factory method para crear una nueva notificación.
     */
    public static Notification create(String type, String recipient, String subject, String message) {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("El tipo de notificación no puede estar vacío");
        }
        if (recipient == null || recipient.isBlank()) {
            throw new IllegalArgumentException("El destinatario no puede estar vacío");
        }
        return new Notification(
                UUID.randomUUID().toString(),
                type,
                recipient,
                subject,
                message,
                LocalDateTime.now()
        );
    }

    /**
     * Reconstruir desde persistencia.
     */
    public static Notification reconstitute(String id, String type, String recipient,
                                            String subject, String message, LocalDateTime sentAt) {
        return new Notification(id, type, recipient, subject, message, sentAt);
    }

    // ===== Getters =====

    public String getId() { return id; }
    public String getType() { return type; }
    public String getRecipient() { return recipient; }
    public String getSubject() { return subject; }
    public String getMessage() { return message; }
    public LocalDateTime getSentAt() { return sentAt; }

    @Override
    public String toString() {
        return "Notification{type='" + type + "', to='" + recipient + "', subject='" + subject + "'}";
    }
}

