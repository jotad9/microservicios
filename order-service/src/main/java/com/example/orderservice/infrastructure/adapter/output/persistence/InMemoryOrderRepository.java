package com.example.orderservice.infrastructure.adapter.output.persistence;

import com.example.orderservice.domain.model.Order;
import com.example.orderservice.application.port.output.OrderRepositoryPort;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ADAPTADOR DRIVEN: Implementación en memoria del repositorio de pedidos.
 *
 * En Hexagonal Architecture, este es un adaptador de SALIDA (driven).
 * Implementa el puerto OrderRepositoryPort definido en el dominio.
 *
 * En producción se reemplazaría por un JpaOrderRepository sin
 * cambiar ni una línea del dominio o la aplicación.
 */
@Component
public class InMemoryOrderRepository implements OrderRepositoryPort {

    private final Map<String, Order> orders = new ConcurrentHashMap<>();

    @Override
    public Order save(Order order) {
        orders.put(order.getId(), order);
        return order;
    }

    @Override
    public Optional<Order> findById(String id) {
        return Optional.ofNullable(orders.get(id));
    }

    @Override
    public List<Order> findAll() {
        return new ArrayList<>(orders.values());
    }
}

