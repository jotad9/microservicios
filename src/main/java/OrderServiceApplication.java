package com.example.orderservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * =============================================
 * ORDER SERVICE - Punto de entrada
 * =============================================
 * 
 * Este microservicio se encarga de:
 * 1. Recibir pedidos a través de su API REST (POST /api/orders)
 * 2. Guardar los pedidos en una "base de datos" simulada (HashMap en memoria)
 * 3. Publicar un evento OrderCreatedEvent al topic "order-events" de Kafka
 * 4. Escuchar eventos de inventario desde el topic "inventory-events"
 *    para actualizar el estado del pedido (CONFIRMADO o RECHAZADO)
 *
 * Puerto: 8081
 */
@SpringBootApplication
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}

