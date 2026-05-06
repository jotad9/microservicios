package com.example.orderservice.application.port.output;

import com.example.orderservice.domain.model.Order;

/**
 * PUERTO DE SALIDA: Publicación de eventos de pedido.
 *
 * El dominio sabe que necesita publicar eventos cuando se crea un pedido,
 * pero NO sabe que se usa Kafka. Eso es detalle de infraestructura.
 */
public interface OrderEventPublisherPort {

    void publishOrderCreated(Order order);
}

