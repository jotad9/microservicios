package com.example.orderservice.domain.model;

import com.example.orderservice.application.exception.InvalidOrderException;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ENTIDAD DE DOMINIO: Order (Pedido)
 *
 * En Arquitectura Hexagonal / DDD, la entidad de dominio:
 * - Contiene la lógica de negocio (validaciones, transiciones de estado)
 * - NO depende de ningún framework (ni Spring, ni JPA, ni Jackson)
 * - Se protege con encapsulación: no hay setters abiertos para status
 */
public class Order {

    private final String id;
    private final String productId;
    private final int quantity;
    private final String customerEmail;
    private OrderStatus status;
    private final LocalDateTime createdAt;

    /**
     * Constructor privado — usar factory method create().
     */
    private Order(String id, String productId, int quantity, String customerEmail,
                  OrderStatus status, LocalDateTime createdAt) {
        this.id = id;
        this.productId = productId;
        this.quantity = quantity;
        this.customerEmail = customerEmail;
        this.status = status;
        this.createdAt = createdAt;
    }

    /**
     * Factory method para crear un nuevo pedido con validaciones de dominio.
     */
    public static Order create(String productId, int quantity, String customerEmail) {
        if (productId == null || productId.isBlank()) {
            throw new InvalidOrderException("El productId no puede estar vacío");
        }
        if (quantity <= 0) {
            throw new InvalidOrderException("La cantidad debe ser mayor a 0");
        }
        if (customerEmail == null || customerEmail.isBlank()) {
            throw new InvalidOrderException("El email del cliente no puede estar vacío");
        }

        return new Order(
                UUID.randomUUID().toString(),
                productId,
                quantity,
                customerEmail,
                OrderStatus.PENDING,
                LocalDateTime.now()
        );
    }

    /**
     * Reconstruir una Order existente (desde persistencia).
     * No aplica validaciones de creación porque ya fue validado.
     */
    public static Order reconstitute(String id, String productId, int quantity,
                                     String customerEmail, OrderStatus status,
                                     LocalDateTime createdAt) {
        return new Order(id, productId, quantity, customerEmail, status, createdAt);
    }

    // ===== Lógica de dominio: transiciones de estado =====

    public void confirm() {
        if (this.status != OrderStatus.PENDING) {
            throw new InvalidOrderException(
                    "Solo se puede confirmar un pedido PENDING. Estado actual: " + this.status);
        }
        this.status = OrderStatus.CONFIRMED;
    }

    public void reject() {
        if (this.status != OrderStatus.PENDING) {
            throw new InvalidOrderException(
                    "Solo se puede rechazar un pedido PENDING. Estado actual: " + this.status);
        }
        this.status = OrderStatus.REJECTED;
    }

    // ===== Getters (sin setters — inmutabilidad controlada) =====

    public String getId() { return id; }
    public String getProductId() { return productId; }
    public int getQuantity() { return quantity; }
    public String getCustomerEmail() { return customerEmail; }
    public OrderStatus getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    @Override
    public String toString() {
        return "Order{id='" + id + "', productId='" + productId + "', quantity=" + quantity +
                ", status=" + status + ", customerEmail='" + customerEmail + "'}";
    }
}

