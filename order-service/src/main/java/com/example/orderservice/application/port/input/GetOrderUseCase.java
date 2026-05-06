package com.example.orderservice.application.port.input;

import com.example.orderservice.domain.model.Order;

import java.util.List;
import java.util.Optional;

/**
 * PUERTO DE ENTRADA: Caso de uso para consultar pedidos.
 */
public interface GetOrderUseCase {

    Optional<Order> findById(String orderId);

    List<Order> findAll();
}

