package com.example.notificationservice.application.service;

import com.example.notificationservice.domain.port.output.EmailSenderPort;
import com.example.notificationservice.domain.port.output.NotificationRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationApplicationServiceTest {

    @Mock
    private NotificationRepositoryPort notificationRepository;

    @Mock
    private EmailSenderPort emailSender;

    private NotificationApplicationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationApplicationService(notificationRepository, emailSender);
    }

    @Test
    @DisplayName("notifyOrderCreated debe guardar notificación y enviar email")
    void shouldNotifyOrderCreated() {
        service.notifyOrderCreated("order-1", "LAPTOP-001", 2, "test@email.com");

        verify(notificationRepository).save(any());
        verify(emailSender).sendEmail(eq("test@email.com"), any(), any());
    }

    @Test
    @DisplayName("notifyInventoryReserved debe guardar notificación y enviar email")
    void shouldNotifyInventoryReserved() {
        service.notifyInventoryReserved("order-1", "Stock OK", "test@email.com");

        verify(notificationRepository).save(any());
        verify(emailSender).sendEmail(eq("test@email.com"), any(), any());
    }

    @Test
    @DisplayName("notifyInventoryFailed debe guardar notificación y enviar email")
    void shouldNotifyInventoryFailed() {
        service.notifyInventoryFailed("order-1", "Sin stock", "test@email.com");

        verify(notificationRepository).save(any());
        verify(emailSender).sendEmail(eq("test@email.com"), any(), any());
    }

    @Test
    @DisplayName("count debe delegar al repositorio")
    void shouldDelegateCount() {
        when(notificationRepository.count()).thenReturn(5);

        int result = service.count();

        org.junit.jupiter.api.Assertions.assertEquals(5, result);
    }
}


