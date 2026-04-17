package com.example.inventoryservice.domain.exception;

/**
 * Excepción de dominio: producto no encontrado en el inventario.
 */
public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(String productId) {
        super("Producto no encontrado en inventario: " + productId);
    }
}

