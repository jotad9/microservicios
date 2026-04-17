package com.example.orderservice.domain.exception;

/**
 * Excepción de dominio: datos de pedido inválidos o transición de estado ilegal.
 */
public class InvalidOrderException extends RuntimeException {

    public InvalidOrderException(String message) {
        super(message);
    }
}

