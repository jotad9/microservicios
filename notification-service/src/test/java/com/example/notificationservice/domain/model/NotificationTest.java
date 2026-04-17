package com.example.notificationservice.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NotificationTest {

    @Test
    @DisplayName("Debe crear una notificación con datos válidos")
    void shouldCreateNotification() {
        Notification n = Notification.create("ORDER_CREATED", "test@email.com", "Asunto", "Cuerpo");

        assertNotNull(n.getId());
        assertEquals("ORDER_CREATED", n.getType());
        assertEquals("test@email.com", n.getRecipient());
        assertEquals("Asunto", n.getSubject());
        assertEquals("Cuerpo", n.getMessage());
        assertNotNull(n.getSentAt());
    }

    @Test
    @DisplayName("Debe lanzar excepción si tipo está vacío")
    void shouldThrowWhenTypeBlank() {
        assertThrows(IllegalArgumentException.class,
                () -> Notification.create("", "test@email.com", "Asunto", "Cuerpo"));
    }

    @Test
    @DisplayName("Debe lanzar excepción si destinatario está vacío")
    void shouldThrowWhenRecipientBlank() {
        assertThrows(IllegalArgumentException.class,
                () -> Notification.create("ORDER_CREATED", "", "Asunto", "Cuerpo"));
    }

    @Test
    @DisplayName("Debe reconstruir desde persistencia")
    void shouldReconstitute() {
        Notification original = Notification.create("ORDER_CREATED", "a@b.com", "S", "M");
        Notification reconstituted = Notification.reconstitute(
                original.getId(), original.getType(), original.getRecipient(),
                original.getSubject(), original.getMessage(), original.getSentAt()
        );

        assertEquals(original.getId(), reconstituted.getId());
        assertEquals(original.getType(), reconstituted.getType());
    }
}

