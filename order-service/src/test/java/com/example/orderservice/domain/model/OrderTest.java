package com.example.orderservice.domain.model;

import com.example.orderservice.application.exception.InvalidOrderException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TDD: Tests unitarios para la entidad de dominio Order.
 * Sin dependencias de framework — puro Java + JUnit.
 */
class OrderTest {

    @Nested
    @DisplayName("Creación de Order")
    class Creation {

        @Test
        @DisplayName("Debe crear un pedido con estado PENDING y fecha no nula")
        void shouldCreateOrderWithPendingStatus() {
            Order order = Order.create("LAPTOP-001", 2, "test@email.com");

            assertNotNull(order.getId());
            assertEquals("LAPTOP-001", order.getProductId());
            assertEquals(2, order.getQuantity());
            assertEquals("test@email.com", order.getCustomerEmail());
            assertEquals(OrderStatus.PENDING, order.getStatus());
            assertNotNull(order.getCreatedAt());
        }

        @Test
        @DisplayName("Debe lanzar excepción si productId es vacío")
        void shouldThrowWhenProductIdIsBlank() {
            assertThrows(InvalidOrderException.class,
                    () -> Order.create("", 2, "test@email.com"));
        }

        @Test
        @DisplayName("Debe lanzar excepción si productId es null")
        void shouldThrowWhenProductIdIsNull() {
            assertThrows(InvalidOrderException.class,
                    () -> Order.create(null, 2, "test@email.com"));
        }

        @Test
        @DisplayName("Debe lanzar excepción si cantidad es 0 o negativa")
        void shouldThrowWhenQuantityIsZeroOrNegative() {
            assertThrows(InvalidOrderException.class,
                    () -> Order.create("LAPTOP-001", 0, "test@email.com"));
            assertThrows(InvalidOrderException.class,
                    () -> Order.create("LAPTOP-001", -1, "test@email.com"));
        }

        @Test
        @DisplayName("Debe lanzar excepción si email es vacío")
        void shouldThrowWhenEmailIsBlank() {
            assertThrows(InvalidOrderException.class,
                    () -> Order.create("LAPTOP-001", 2, ""));
        }

        @Test
        @DisplayName("Debe lanzar excepción si email es null")
        void shouldThrowWhenEmailIsNull() {
            assertThrows(InvalidOrderException.class,
                    () -> Order.create("LAPTOP-001", 2, null));
        }
    }

    @Nested
    @DisplayName("Transiciones de estado")
    class StatusTransitions {

        @Test
        @DisplayName("PENDING → CONFIRMED es válida")
        void shouldConfirmPendingOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");

            order.confirm();

            assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        }

        @Test
        @DisplayName("PENDING → REJECTED es válida")
        void shouldRejectPendingOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");

            order.reject();

            assertEquals(OrderStatus.REJECTED, order.getStatus());
        }

        @Test
        @DisplayName("CONFIRMED → CONFIRMED es inválida")
        void shouldNotConfirmAlreadyConfirmedOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");
            order.confirm();

            assertThrows(InvalidOrderException.class, order::confirm);
        }

        @Test
        @DisplayName("REJECTED → CONFIRMED es inválida")
        void shouldNotConfirmRejectedOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");
            order.reject();

            assertThrows(InvalidOrderException.class, order::confirm);
        }

        @Test
        @DisplayName("CONFIRMED → REJECTED es inválida")
        void shouldNotRejectConfirmedOrder() {
            Order order = Order.create("LAPTOP-001", 1, "test@email.com");
            order.confirm();

            assertThrows(InvalidOrderException.class, order::reject);
        }
    }

    @Nested
    @DisplayName("Reconstitución desde persistencia")
    class Reconstitution {

        @Test
        @DisplayName("Debe reconstruir un Order con todos sus campos")
        void shouldReconstituteOrder() {
            Order original = Order.create("PHONE-001", 3, "user@test.com");
            Order reconstituted = Order.reconstitute(
                    original.getId(), original.getProductId(), original.getQuantity(),
                    original.getCustomerEmail(), original.getStatus(), original.getCreatedAt()
            );

            assertEquals(original.getId(), reconstituted.getId());
            assertEquals(original.getProductId(), reconstituted.getProductId());
            assertEquals(original.getQuantity(), reconstituted.getQuantity());
            assertEquals(original.getCustomerEmail(), reconstituted.getCustomerEmail());
            assertEquals(original.getStatus(), reconstituted.getStatus());
            assertEquals(original.getCreatedAt(), reconstituted.getCreatedAt());
        }
    }
}

