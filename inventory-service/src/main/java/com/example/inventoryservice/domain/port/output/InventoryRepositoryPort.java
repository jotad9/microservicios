package com.example.inventoryservice.domain.port.output;

import com.example.inventoryservice.domain.model.InventoryItem;

import java.util.List;
import java.util.Optional;

/**
 * PUERTO DE SALIDA: Persistencia de inventario.
 */
public interface InventoryRepositoryPort {

    Optional<InventoryItem> findByProductId(String productId);

    List<InventoryItem> findAll();

    InventoryItem save(InventoryItem item);
}

