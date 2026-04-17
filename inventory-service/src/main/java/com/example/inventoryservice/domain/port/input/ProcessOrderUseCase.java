package com.example.inventoryservice.domain.port.input;

import com.example.inventoryservice.domain.model.ReservationResult;

/**
 * PUERTO DE ENTRADA: Caso de uso para procesar pedidos contra el inventario.
 */
public interface ProcessOrderUseCase {

    ReservationResult processOrder(String orderId, String productId, int quantity);
}

