package com.example.inventoryservice.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TDD: Tests unitarios para la entidad de dominio InventoryItem.
 */
class InventoryItemTest {

    @Nested
    @DisplayName("Creación")
    class Creation {

        @Test
        @DisplayName("Debe crear un item con datos válidos")
        void shouldCreateItem() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop Gaming", 10);

            assertEquals("LAPTOP-001", item.getProductId());
            assertEquals("Laptop Gaming", item.getProductName());
            assertEquals(10, item.getAvailableQuantity());
        }

        @Test
        @DisplayName("Debe lanzar excepción si productId es vacío")
        void shouldThrowWhenProductIdBlank() {
            assertThrows(IllegalArgumentException.class,
                    () -> new InventoryItem("", "Laptop", 10));
        }

        @Test
        @DisplayName("Debe lanzar excepción si stock es negativo")
        void shouldThrowWhenNegativeStock() {
            assertThrows(IllegalArgumentException.class,
                    () -> new InventoryItem("LAPTOP-001", "Laptop", -1));
        }
    }

    @Nested
    @DisplayName("Reserva de stock")
    class StockReservation {

        @Test
        @DisplayName("Debe reservar stock cuando hay suficiente")
        void shouldReserveWhenEnoughStock() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 10);

            boolean result = item.reserveStock(3);

            assertTrue(result);
            assertEquals(7, item.getAvailableQuantity());
        }

        @Test
        @DisplayName("No debe reservar cuando no hay suficiente stock")
        void shouldNotReserveWhenInsufficientStock() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 2);

            boolean result = item.reserveStock(5);

            assertFalse(result);
            assertEquals(2, item.getAvailableQuantity()); // No cambió
        }

        @Test
        @DisplayName("Debe reservar exactamente todo el stock")
        void shouldReserveExactStock() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 5);

            boolean result = item.reserveStock(5);

            assertTrue(result);
            assertEquals(0, item.getAvailableQuantity());
        }

        @Test
        @DisplayName("Debe lanzar excepción si cantidad a reservar es 0 o negativa")
        void shouldThrowWhenReservingZeroOrNegative() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 10);

            assertThrows(IllegalArgumentException.class, () -> item.reserveStock(0));
            assertThrows(IllegalArgumentException.class, () -> item.reserveStock(-1));
        }
    }

    @Nested
    @DisplayName("Consulta de stock")
    class StockQuery {

        @Test
        @DisplayName("hasStock debe retornar true si hay suficiente")
        void shouldReturnTrueWhenEnough() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 10);
            assertTrue(item.hasStock(5));
        }

        @Test
        @DisplayName("hasStock debe retornar false si no hay suficiente")
        void shouldReturnFalseWhenInsufficient() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 2);
            assertFalse(item.hasStock(5));
        }
    }
}

