package com.example.inventoryservice.application.service;

import com.example.inventoryservice.domain.model.InventoryItem;
import com.example.inventoryservice.domain.model.ReservationResult;
import com.example.inventoryservice.domain.port.input.GetInventoryUseCase;
import com.example.inventoryservice.domain.port.input.ProcessOrderUseCase;
import com.example.inventoryservice.domain.port.output.InventoryEventPublisherPort;
import com.example.inventoryservice.domain.port.output.InventoryRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * SERVICIO DE APLICACIÓN: Orquesta los casos de uso del inventario.
 */
@Service
public class InventoryApplicationService implements ProcessOrderUseCase, GetInventoryUseCase {

    private static final Logger log = LoggerFactory.getLogger(InventoryApplicationService.class);

    private final InventoryRepositoryPort inventoryRepository;
    private final InventoryEventPublisherPort inventoryEventPublisher;

    public InventoryApplicationService(InventoryRepositoryPort inventoryRepository,
                                       InventoryEventPublisherPort inventoryEventPublisher) {
        this.inventoryRepository = inventoryRepository;
        this.inventoryEventPublisher = inventoryEventPublisher;
    }

    @Override
    public ReservationResult processOrder(String orderId, String productId, int quantity) {
        log.info("🔍 Procesando pedido {}: producto={}, cantidad={}", orderId, productId, quantity);

        Optional<InventoryItem> optionalItem = inventoryRepository.findByProductId(productId);

        // Caso 1: Producto no encontrado
        if (optionalItem.isEmpty()) {
            log.warn("⚠️ Producto {} no encontrado en inventario", productId);
            ReservationResult result = ReservationResult.failure(
                    orderId, productId, "Producto no encontrado en el catálogo");
            inventoryEventPublisher.publishInventoryResult(result);
            return result;
        }

        InventoryItem item = optionalItem.get();

        // Caso 2: Intentar reservar stock
        if (item.reserveStock(quantity)) {
            inventoryRepository.save(item);
            log.info("✅ Stock reservado para pedido {}: {} x {} (quedan {})",
                    orderId, item.getProductName(), quantity, item.getAvailableQuantity());

            ReservationResult result = ReservationResult.success(
                    orderId, productId,
                    "Stock reservado: " + quantity + " unidades de " + item.getProductName());
            inventoryEventPublisher.publishInventoryResult(result);
            return result;

        } else {
            log.warn("❌ Stock insuficiente para pedido {}: solicitado={}, disponible={}",
                    orderId, quantity, item.getAvailableQuantity());

            ReservationResult result = ReservationResult.failure(
                    orderId, productId,
                    "Stock insuficiente. Solicitado: " + quantity +
                            ", Disponible: " + item.getAvailableQuantity());
            inventoryEventPublisher.publishInventoryResult(result);
            return result;
        }
    }

    @Override
    public List<InventoryItem> findAll() {
        return inventoryRepository.findAll();
    }

    @Override
    public Optional<InventoryItem> findByProductId(String productId) {
        return inventoryRepository.findByProductId(productId);
    }
}

