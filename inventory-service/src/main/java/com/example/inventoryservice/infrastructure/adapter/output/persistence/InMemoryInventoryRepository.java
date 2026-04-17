package com.example.inventoryservice.infrastructure.adapter.output.persistence;

import com.example.inventoryservice.domain.model.InventoryItem;
import com.example.inventoryservice.domain.port.output.InventoryRepositoryPort;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ADAPTADOR DRIVEN: Repositorio de inventario en memoria.
 * Implementa el puerto InventoryRepositoryPort.
 * Precarga datos de ejemplo al arrancar.
 */
@Component
public class InMemoryInventoryRepository implements InventoryRepositoryPort {

    private static final Logger log = LoggerFactory.getLogger(InMemoryInventoryRepository.class);
    private final Map<String, InventoryItem> inventory = new ConcurrentHashMap<>();

    @PostConstruct
    public void initializeInventory() {
        inventory.put("LAPTOP-001", new InventoryItem("LAPTOP-001", "Laptop Gaming Pro", 10));
        inventory.put("PHONE-001", new InventoryItem("PHONE-001", "Smartphone Ultra", 25));
        inventory.put("TABLET-001", new InventoryItem("TABLET-001", "Tablet Air", 15));
        inventory.put("HEADSET-001", new InventoryItem("HEADSET-001", "Auriculares Wireless", 50));
        inventory.put("MOUSE-001", new InventoryItem("MOUSE-001", "Mouse Ergonómico", 100));

        log.info("📦 Inventario inicializado con {} productos:", inventory.size());
        inventory.values().forEach(item -> log.info("   → {}", item));
    }

    @Override
    public Optional<InventoryItem> findByProductId(String productId) {
        return Optional.ofNullable(inventory.get(productId));
    }

    @Override
    public List<InventoryItem> findAll() {
        return new ArrayList<>(inventory.values());
    }

    @Override
    public InventoryItem save(InventoryItem item) {
        inventory.put(item.getProductId(), item);
        return item;
    }
}

