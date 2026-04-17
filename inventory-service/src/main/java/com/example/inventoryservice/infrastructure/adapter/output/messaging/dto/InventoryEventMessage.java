package com.example.inventoryservice.infrastructure.adapter.output.messaging.dto;

import java.time.LocalDateTime;

/**
 * DTO de infraestructura para el mensaje Kafka de evento de inventario.
 */
public class InventoryEventMessage {

    private String orderId;
    private String productId;
    private String status;
    private String message;
    private LocalDateTime timestamp;

    public InventoryEventMessage() {}

    public InventoryEventMessage(String orderId, String productId, String status,
                                 String message, LocalDateTime timestamp) {
        this.orderId = orderId;
        this.productId = productId;
        this.status = status;
        this.message = message;
        this.timestamp = timestamp;
    }

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
}

