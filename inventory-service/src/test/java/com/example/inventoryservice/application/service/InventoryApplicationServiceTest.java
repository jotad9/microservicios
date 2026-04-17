package com.example.inventoryservice.application.service;

import com.example.inventoryservice.domain.model.InventoryItem;
import com.example.inventoryservice.domain.model.ReservationResult;
import com.example.inventoryservice.domain.model.ReservationStatus;
import com.example.inventoryservice.domain.port.output.InventoryEventPublisherPort;
import com.example.inventoryservice.domain.port.output.InventoryRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryApplicationServiceTest {

    @Mock
    private InventoryRepositoryPort inventoryRepository;

    @Mock
    private InventoryEventPublisherPort inventoryEventPublisher;

    private InventoryApplicationService service;

    @BeforeEach
    void setUp() {
        service = new InventoryApplicationService(inventoryRepository, inventoryEventPublisher);
    }

    @Nested
    @DisplayName("processOrder")
    class ProcessOrder {

        @Test
        @DisplayName("Debe reservar stock y publicar evento RESERVED")
        void shouldReserveAndPublishSuccess() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 10);
            when(inventoryRepository.findByProductId("LAPTOP-001")).thenReturn(Optional.of(item));

            ReservationResult result = service.processOrder("order-1", "LAPTOP-001", 3);

            assertEquals(ReservationStatus.RESERVED, result.getStatus());
            assertEquals(7, item.getAvailableQuantity());
            verify(inventoryRepository).save(item);

            ArgumentCaptor<ReservationResult> captor = ArgumentCaptor.forClass(ReservationResult.class);
            verify(inventoryEventPublisher).publishInventoryResult(captor.capture());
            assertTrue(captor.getValue().isReserved());
        }

        @Test
        @DisplayName("Debe fallar cuando producto no existe")
        void shouldFailWhenProductNotFound() {
            when(inventoryRepository.findByProductId("NONEXIST")).thenReturn(Optional.empty());

            ReservationResult result = service.processOrder("order-1", "NONEXIST", 1);

            assertEquals(ReservationStatus.FAILED, result.getStatus());
            verify(inventoryRepository, never()).save(any());
            verify(inventoryEventPublisher).publishInventoryResult(any());
        }

        @Test
        @DisplayName("Debe fallar cuando no hay stock suficiente")
        void shouldFailWhenInsufficientStock() {
            InventoryItem item = new InventoryItem("LAPTOP-001", "Laptop", 2);
            when(inventoryRepository.findByProductId("LAPTOP-001")).thenReturn(Optional.of(item));

            ReservationResult result = service.processOrder("order-1", "LAPTOP-001", 5);

            assertEquals(ReservationStatus.FAILED, result.getStatus());
            assertEquals(2, item.getAvailableQuantity()); // Sin cambiar
            verify(inventoryRepository, never()).save(any());

            ArgumentCaptor<ReservationResult> captor = ArgumentCaptor.forClass(ReservationResult.class);
            verify(inventoryEventPublisher).publishInventoryResult(captor.capture());
            assertFalse(captor.getValue().isReserved());
        }
    }
}

