package com.example.inventoryservice.infrastructure.adapter.input.rest;

import com.example.inventoryservice.domain.model.InventoryItem;
import com.example.inventoryservice.domain.port.input.GetInventoryUseCase;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * ADAPTADOR DRIVING: API REST para consultar inventario.
 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryRestController {

    private final GetInventoryUseCase getInventoryUseCase;

    public InventoryRestController(GetInventoryUseCase getInventoryUseCase) {
        this.getInventoryUseCase = getInventoryUseCase;
    }

    @GetMapping
    public ResponseEntity<List<InventoryItem>> getAllInventory() {
        return ResponseEntity.ok(getInventoryUseCase.findAll());
    }

    @GetMapping("/{productId}")
    public ResponseEntity<InventoryItem> getByProductId(@PathVariable String productId) {
        return getInventoryUseCase.findByProductId(productId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}

