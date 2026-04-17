package com.example.inventoryservice.domain.port.input;

import com.example.inventoryservice.domain.model.InventoryItem;

import java.util.List;
import java.util.Optional;

/**
 * PUERTO DE ENTRADA: Caso de uso para consultar inventario.
 */
public interface GetInventoryUseCase {

    List<InventoryItem> findAll();

    Optional<InventoryItem> findByProductId(String productId);
}

