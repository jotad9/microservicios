package com.example.notificationservice.infrastructure.adapter.input.messaging.dto;

import java.time.LocalDateTime;

/**
 * DTO para el mensaje Kafka de evento de inventario.
 */
public class InventoryEventMessage {

    private String orderId;
    private String productId;
    private String status;
    private String message;
    private LocalDateTime timestamp;

    public InventoryEventMessage() {}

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

