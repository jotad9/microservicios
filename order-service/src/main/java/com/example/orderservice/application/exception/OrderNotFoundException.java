package com.example.orderservice.application.exception;

/**
 * Excepción de dominio: pedido no encontrado.
 */
public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(String orderId) {
        super("Pedido no encontrado: " + orderId);
    }
}

