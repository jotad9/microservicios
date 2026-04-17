package com.example.inventoryservice.infrastructure.adapter.input.messaging.dto;

import java.time.LocalDateTime;

/**
 * DTO de infraestructura para el mensaje Kafka de pedido creado.
 * Recibido desde order-service a través del topic "order-events".
 */
public class OrderCreatedEventMessage {

    private String orderId;
    private String productId;
    private int quantity;
    private String customerEmail;
    private LocalDateTime timestamp;

    public OrderCreatedEventMessage() {}

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
}

