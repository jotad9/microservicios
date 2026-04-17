package com.example.inventoryservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * =============================================
 * INVENTORY SERVICE - Punto de entrada
 * =============================================
 * 
 * Este microservicio se encarga de:
 * 1. Mantener el inventario de productos (stock disponible)
 * 2. Escuchar eventos de pedidos desde el topic "order-events"
 * 3. Verificar si hay suficiente stock para el pedido
 * 4. Reservar el stock si es posible
 * 5. Publicar resultado al topic "inventory-events"
 * 
 * Puerto: 8082
 * 
 * CONCEPTO: Este servicio es un ejemplo de patrón SAGA simplificado.
 * En un sistema real, si el inventario no puede reservarse, se 
 * necesita una compensación (rollback distribuido).
 */
@SpringBootApplication
public class InventoryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}

