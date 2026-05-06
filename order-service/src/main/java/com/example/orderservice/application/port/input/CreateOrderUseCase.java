package com.example.orderservice.application.port.input;

import com.example.orderservice.domain.model.Order;

/**
 * PUERTO DE ENTRADA: Caso de uso para crear pedidos.
 *
 * En Hexagonal Architecture, los puertos de entrada definen
 * QUÉ puede hacer el sistema, sin decir CÓMO.
 * Los adaptadores driving (REST, Kafka) usan este puerto.
 */
public interface CreateOrderUseCase {

    Order createOrder(String productId, int quantity, String customerEmail);
}

