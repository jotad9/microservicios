package com.example.inventoryservice.domain.model;

/**
 * ENTIDAD DE DOMINIO: InventoryItem (Producto en Inventario)
 *
 * Contiene lógica de negocio para gestión de stock.
 * NO depende de ningún framework.
 */
public class InventoryItem {

    private final String productId;
    private final String productName;
    private int availableQuantity;

    public InventoryItem(String productId, String productName, int availableQuantity) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("El productId no puede estar vacío");
        }
        if (availableQuantity < 0) {
            throw new IllegalArgumentException("El stock no puede ser negativo");
        }
        this.productId = productId;
        this.productName = productName;
        this.availableQuantity = availableQuantity;
    }

    /**
     * Intenta reservar stock. Retorna true si se pudo, false si no hay suficiente.
     */
    public synchronized boolean reserveStock(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("La cantidad a reservar debe ser mayor a 0");
        }
        if (availableQuantity >= quantity) {
            availableQuantity -= quantity;
            return true;
        }
        return false;
    }

    public boolean hasStock(int quantity) {
        return availableQuantity >= quantity;
    }

    // ===== Getters (sin setters para stock — solo via reserveStock) =====

    public String getProductId() { return productId; }
    public String getProductName() { return productName; }
    public int getAvailableQuantity() { return availableQuantity; }

    @Override
    public String toString() {
        return "InventoryItem{productId='" + productId + "', name='" + productName +
                "', stock=" + availableQuantity + "}";
    }
}

