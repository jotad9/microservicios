package com.example.inventoryservice.domain.port.output;

import com.example.inventoryservice.domain.model.ReservationResult;

/**
 * PUERTO DE SALIDA: Publicación de eventos de inventario.
 * El dominio sabe que necesita publicar resultados, pero no sabe que es Kafka.
 */
public interface InventoryEventPublisherPort {

    void publishInventoryResult(ReservationResult result);
}

