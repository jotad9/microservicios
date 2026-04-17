package com.example.notificationservice.domain.port.input;

/**
 * PUERTO DE ENTRADA: Notificar cuando se crea un pedido.
 */
public interface NotifyOrderCreatedUseCase {

    void notifyOrderCreated(String orderId, String productId, int quantity, String customerEmail);
}

