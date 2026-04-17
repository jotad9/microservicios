package com.example.inventoryservice.domain.model;

/**
 * Value Object: Resultado de procesar una reserva de inventario.
 */
public class ReservationResult {

    private final String orderId;
    private final String productId;
    private final ReservationStatus status;
    private final String message;

    public ReservationResult(String orderId, String productId, ReservationStatus status, String message) {
        this.orderId = orderId;
        this.productId = productId;
        this.status = status;
        this.message = message;
    }

    public static ReservationResult success(String orderId, String productId, String message) {
        return new ReservationResult(orderId, productId, ReservationStatus.RESERVED, message);
    }

    public static ReservationResult failure(String orderId, String productId, String message) {
        return new ReservationResult(orderId, productId, ReservationStatus.FAILED, message);
    }

    public boolean isReserved() { return status == ReservationStatus.RESERVED; }

    public String getOrderId() { return orderId; }
    public String getProductId() { return productId; }
    public ReservationStatus getStatus() { return status; }
    public String getMessage() { return message; }
}

