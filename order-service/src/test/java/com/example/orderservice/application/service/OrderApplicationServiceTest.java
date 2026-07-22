package com.example.orderservice.application.service;

import com.example.orderservice.application.exception.InvalidOrderException;
import com.example.orderservice.application.exception.OrderNotFoundException;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderStatus;
import com.example.orderservice.application.port.output.OrderEventPublisherPort;
import com.example.orderservice.application.port.output.OrderRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * TDD: Tests unitarios del servicio de aplicación.
 * Se mockean los puertos de salida (repositorio y publisher).
 */
@ExtendWith(MockitoExtension.class)
class OrderApplicationServiceTest {

    @Mock
    private OrderRepositoryPort orderRepository;

    @Mock
    private OrderEventPublisherPort orderEventPublisher;

    private OrderApplicationService service;

    @BeforeEach
    void setUp() {
        service = new OrderApplicationService(orderRepository, orderEventPublisher);
    }

    @Nested
    @DisplayName("createOrder")
    class CreateOrder {

        @Test
        @DisplayName("Debe crear pedido, guardarlo y publicar evento")
        void shouldCreateSaveAndPublish() {
            when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

            Order result = service.createOrder("LAPTOP-001", 2, "test@email.com");

            assertNotNull(result);
            assertEquals("LAPTOP-001", result.getProductId());
            assertEquals(2, result.getQuantity());
            assertEquals(OrderStatus.PENDING, result.getStatus());

            verify(orderRepository, times(1)).save(any(Order.class));
            verify(orderEventPublisher, times(1)).publishOrderCreated(any(Order.class));
        }

        @Test
        @DisplayName("Debe propagar InvalidOrderException si datos inválidos")
        void shouldThrowOnInvalidData() {
            assertThrows(InvalidOrderException.class,
                    () -> service.createOrder("", 2, "test@email.com"));

            verify(orderRepository, never()).save(any());
            verify(orderEventPublisher, never()).publishOrderCreated(any());
        }
    }

    @Nested
    @DisplayName("updateOrderStatus")
    class UpdateStatus {

        @Test
        @DisplayName("Debe confirmar un pedido PENDING")
        void shouldConfirmPendingOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

            service.updateOrderStatus(order.getId(), OrderStatus.CONFIRMED);

            assertEquals(OrderStatus.CONFIRMED, order.getStatus());
            verify(orderRepository).save(order);
        }

        @Test
        @DisplayName("Debe rechazar un pedido PENDING")
        void shouldRejectPendingOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

            service.updateOrderStatus(order.getId(), OrderStatus.REJECTED);

            assertEquals(OrderStatus.REJECTED, order.getStatus());
            verify(orderRepository).save(order);
        }

        @Test
        @DisplayName("Debe lanzar OrderNotFoundException si no existe")
        void shouldThrowWhenOrderNotFound() {
            when(orderRepository.findById("nonexistent")).thenReturn(Optional.empty());

            assertThrows(OrderNotFoundException.class,
                    () -> service.updateOrderStatus("nonexistent", OrderStatus.CONFIRMED));
        }
    }

    @Nested
    @DisplayName("Consultas")
    class Queries {

        @Test
        @DisplayName("findById debe delegar al repositorio")
        void shouldDelegateFindById() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");
            when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

            Optional<Order> result = service.findById(order.getId());

            assertTrue(result.isPresent());
            assertEquals(order.getId(), result.get().getId());
        }

        @Test
        @DisplayName("findAll debe delegar al repositorio")
        void shouldDelegateFindAll() {
            Order order1 = Order.create("LAPTOP-001", 1, "a@test.com");
            Order order2 = Order.create("PHONE-001", 2, "b@test.com");
            when(orderRepository.findAll()).thenReturn(List.of(order1, order2));

            List<Order> result = service.findAll();

            assertEquals(2, result.size());
        }
    }
}


