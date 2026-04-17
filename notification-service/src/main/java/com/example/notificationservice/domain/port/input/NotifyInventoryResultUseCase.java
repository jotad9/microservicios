package com.example.notificationservice.domain.port.input;

/**
 * PUERTO DE ENTRADA: Notificar resultado de inventario.
 */
public interface NotifyInventoryResultUseCase {

    void notifyInventoryReserved(String orderId, String message, String customerEmail);

    void notifyInventoryFailed(String orderId, String reason, String customerEmail);
}

