package com.example.orderservice.application.port.input;

import com.example.orderservice.domain.model.OrderStatus;

/**
 * PUERTO DE ENTRADA: Caso de uso para actualizar el estado de un pedido.
 * Usado por el listener de eventos de inventario.
 */
public interface UpdateOrderStatusUseCase {

    void updateOrderStatus(String orderId, OrderStatus newStatus);
}

