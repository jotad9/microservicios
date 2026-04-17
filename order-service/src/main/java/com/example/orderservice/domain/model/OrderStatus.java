package com.example.orderservice.domain.model;

/**
 * Estados posibles de un pedido en el dominio.
 *
 * PENDING   → Recién creado, esperando confirmación de inventario
 * CONFIRMED → Inventario reservado con éxito
 * REJECTED  → No hay suficiente inventario
 */
public enum OrderStatus {
    PENDING,
    CONFIRMED,
    REJECTED
}

