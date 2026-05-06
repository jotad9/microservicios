package com.example.orderservice.application.port.output;

import com.example.orderservice.domain.model.Order;

import java.util.List;
import java.util.Optional;

/**
 * PUERTO DE SALIDA: Persistencia de pedidos.
 *
 * En Hexagonal Architecture, los puertos de salida definen
 * QUÉ necesita el dominio del mundo exterior (persistencia),
 * sin decir CÓMO se implementa (HashMap, JPA, MongoDB, etc.).
 */
public interface OrderRepositoryPort {

    Order save(Order order);

    Optional<Order> findById(String id);

    List<Order> findAll();
}

