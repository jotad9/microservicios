package com.example.inventoryservice.domain.exception;

/**
 * Excepción de dominio: stock insuficiente.
 */
public class InsufficientStockException extends RuntimeException {

    public InsufficientStockException(String productId, int requested, int available) {
        super("Stock insuficiente para " + productId +
                ". Solicitado: " + requested + ", Disponible: " + available);
    }
}

