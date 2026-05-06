package com.example.orderservice.application.service;

import com.example.orderservice.application.exception.OrderNotFoundException;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderStatus;
import com.example.orderservice.application.port.input.CreateOrderUseCase;
import com.example.orderservice.application.port.input.GetOrderUseCase;
import com.example.orderservice.application.port.input.UpdateOrderStatusUseCase;
import com.example.orderservice.application.port.output.OrderEventPublisherPort;
import com.example.orderservice.application.port.output.OrderRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * SERVICIO DE APLICACIÓN: Orquesta los casos de uso de pedidos.
 *
 * En Hexagonal/DDD, la capa Application:
 * - Implementa los puertos de entrada (use cases)
 * - Orquesta la lógica usando entidades de dominio + puertos de salida
 * - NO contiene lógica de negocio pura (esa está en las entidades)
 * - NO conoce detalles de infraestructura (Kafka, REST, DB)
 */
@Service
public class OrderApplicationService implements CreateOrderUseCase, GetOrderUseCase, UpdateOrderStatusUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderApplicationService.class);

    private final OrderRepositoryPort orderRepository;
    private final OrderEventPublisherPort orderEventPublisher;

    public OrderApplicationService(OrderRepositoryPort orderRepository,
                                   OrderEventPublisherPort orderEventPublisher) {
        this.orderRepository = orderRepository;
        this.orderEventPublisher = orderEventPublisher;
    }

    @Override
    public Order createOrder(String productId, int quantity, String customerEmail) {
        // 1. Crear entidad de dominio (las validaciones están en Order.create)
        Order order = Order.create(productId, quantity, customerEmail);

        // 2. Persistir
        orderRepository.save(order);
        log.info("📦 Nuevo pedido creado: {}", order);

        // 3. Publicar evento (el puerto abstrae Kafka)
        orderEventPublisher.publishOrderCreated(order);

        return order;
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return orderRepository.findById(orderId);
    }

    @Override
    public List<Order> findAll() {
        return orderRepository.findAll();
    }

    @Override
    public void updateOrderStatus(String orderId, OrderStatus newStatus) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        OrderStatus previousStatus = order.getStatus();

        // La lógica de transición de estado está en la entidad de dominio
        if (newStatus == OrderStatus.CONFIRMED) {
            order.confirm();
        } else if (newStatus == OrderStatus.REJECTED) {
            order.reject();
        }

        orderRepository.save(order);
        log.info("📋 Pedido {} actualizado: {} → {}", orderId, previousStatus, newStatus);
    }
}

