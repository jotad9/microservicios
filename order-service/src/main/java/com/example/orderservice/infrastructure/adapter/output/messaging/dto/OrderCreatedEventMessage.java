package com.example.orderservice.infrastructure.adapter.output.messaging.dto;

import java.time.LocalDateTime;

/**
 * DTO de infraestructura para el mensaje Kafka de pedido creado.
 * Vive en infraestructura porque es un detalle de serialización.
 */
public class OrderCreatedEventMessage {

    private String orderId;
    private String productId;
    private int quantity;
    private String customerEmail;
    private LocalDateTime timestamp;

    public OrderCreatedEventMessage() {
    }

    public OrderCreatedEventMessage(String orderId, String productId, int quantity,
                                    String customerEmail, LocalDateTime timestamp) {
        this.orderId = orderId;
        this.productId = productId;
        this.quantity = quantity;
        this.customerEmail = customerEmail;
        this.timestamp = timestamp;
    }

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

