package com.example.orderservice.infrastructure.adapter.output.persistence;

import com.example.orderservice.domain.model.Order;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TDD: Tests del adaptador de persistencia en memoria.
 */
class InMemoryOrderRepositoryTest {

    private InMemoryOrderRepository repository;

    @BeforeEach
    void setUp() {
        repository = new InMemoryOrderRepository();
    }

    @Test
    @DisplayName("Debe guardar y recuperar un pedido por ID")
    void shouldSaveAndFindById() {
        Order order = Order.create("LAPTOP-001", 2, "test@email.com");

        repository.save(order);
        Optional<Order> found = repository.findById(order.getId());

        assertTrue(found.isPresent());
        assertEquals(order.getId(), found.get().getId());
        assertEquals("LAPTOP-001", found.get().getProductId());
    }

    @Test
    @DisplayName("Debe retornar Optional vacío si no existe")
    void shouldReturnEmptyWhenNotFound() {
        Optional<Order> found = repository.findById("nonexistent");
        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("Debe listar todos los pedidos")
    void shouldFindAll() {
        Order order1 = Order.create("LAPTOP-001", 1, "a@test.com");
        Order order2 = Order.create("PHONE-001", 2, "b@test.com");

        repository.save(order1);
        repository.save(order2);

        List<Order> all = repository.findAll();
        assertEquals(2, all.size());
    }

    @Test
    @DisplayName("Debe sobreescribir al guardar con mismo ID")
    void shouldOverwriteOnSave() {
        Order order = Order.create("LAPTOP-001", 1, "test@email.com");
        repository.save(order);

        order.confirm();
        repository.save(order);

        Optional<Order> found = repository.findById(order.getId());
        assertTrue(found.isPresent());
        assertEquals(com.example.orderservice.domain.model.OrderStatus.CONFIRMED, found.get().getStatus());
    }
}

