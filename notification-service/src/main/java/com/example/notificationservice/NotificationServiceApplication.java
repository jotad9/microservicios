package com.example.notificationservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * =============================================
 * NOTIFICATION SERVICE - Punto de entrada
 * =============================================
 * 
 * Este microservicio se encarga de:
 * 1. Escuchar el topic "order-events" → Notifica "Nuevo pedido recibido"
 * 2. Escuchar el topic "inventory-events" → Notifica resultado del inventario
 * 3. Simular el envío de emails/SMS/push notifications
 * 4. Guardar historial de notificaciones consultable por REST
 * 
 * Puerto: 8083
 * 
 * CONCEPTO: Este servicio demuestra cómo un microservicio puede
 * suscribirse a MÚLTIPLES topics de Kafka y reaccionar a eventos
 * de diferentes fuentes.
 */
@SpringBootApplication
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}

