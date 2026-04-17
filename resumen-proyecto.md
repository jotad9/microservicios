
# ✅ Proyecto de Microservicios con Kafka - CREADO

## 📂 Estructura Final

```
demo/
├── pom.xml                          ← POM padre (agregador Maven)
├── docker-compose.yml               ← Kafka con Docker (KRaft, sin Zookeeper)
├── README.md                        ← 📖 DOCUMENTACIÓN COMPLETA
│
├── order-service/                   ← 🟢 MICROSERVICIO 1 (Puerto 8081)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/orderservice/
│       │   ├── OrderServiceApplication.java
│       │   ├── config/
│       │   │   ├── KafkaConfig.java         ← Topics + Error Handler
│       │   │   └── JacksonConfig.java       ← Serialización LocalDateTime
│       │   ├── controller/OrderController.java
│       │   ├── service/OrderService.java    ← ⭐ LÓGICA DE NEGOCIO
│       │   ├── model/Order.java, OrderStatus.java
│       │   ├── event/OrderCreatedEvent.java, InventoryEvent.java
│       │   ├── kafka/OrderEventProducer.java, InventoryEventListener.java
│       │   └── repository/OrderRepository.java
│       └── resources/application.properties
│
├── inventory-service/               ← 🔵 MICROSERVICIO 2 (Puerto 8082)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/inventoryservice/
│       │   ├── InventoryServiceApplication.java
│       │   ├── config/
│       │   │   ├── KafkaConfig.java         ← Topics + Error Handler
│       │   │   └── JacksonConfig.java       ← Serialización LocalDateTime
│       │   ├── controller/InventoryController.java
│       │   ├── service/InventoryService.java ← ⭐ LÓGICA DE NEGOCIO
│       │   ├── model/InventoryItem.java
│       │   ├── event/OrderCreatedEvent.java, InventoryEvent.java
│       │   ├── kafka/OrderEventListener.java, InventoryEventProducer.java
│       │   └── repository/InventoryRepository.java (con datos precargados)
│       └── resources/application.properties
│
└── notification-service/            ← 🟣 MICROSERVICIO 3 (Puerto 8083)
    ├── pom.xml
    └── src/main/
        ├── java/com/example/notificationservice/
        │   ├── NotificationServiceApplication.java
        │   ├── config/
        │   │   ├── KafkaConfig.java         ← Topics + Error Handler
        │   │   └── JacksonConfig.java       ← Serialización LocalDateTime
        │   ├── controller/NotificationController.java
        │   ├── service/NotificationService.java ← ⭐ LÓGICA DE NEGOCIO
        │   ├── model/Notification.java
        │   ├── event/OrderCreatedEvent.java, InventoryEvent.java
        │   ├── kafka/OrderEventListener.java, InventoryEventListener.java
        │   └── repository/NotificationRepository.java
        └── resources/application.properties
```

---

## 🔄 Flujo de Comunicación por Kafka

```
 Cliente (curl/Postman)
     │
     │ POST /api/orders
     ▼
┌─────────────┐    Topic: order-events     ┌──────────────────┐
│ ORDER       │ ──────────────────────────► │ INVENTORY        │
│ SERVICE     │                             │ SERVICE          │
│ :8081       │ ◄────────────────────────── │ :8082            │
└─────────────┘    Topic: inventory-events  └──────────────────┘
                          │                          │
                          ▼                          ▼
                   ┌────────────────────────────────────┐
                   │      NOTIFICATION SERVICE           │
                   │            :8083                     │
                   │  (escucha AMBOS topics)             │
                   └────────────────────────────────────┘
```

---

## 🚀 Cómo Ejecutar

### 1. Reimportar Maven en IntelliJ
> **¡IMPORTANTE!** Haz clic derecho en `pom.xml` → Maven → Reload Project

### 2. Arrancar Kafka
```bash
docker-compose up -d
```

### 3. Arrancar los 3 servicios (3 terminales)
```bash
# Terminal 1
cd order-service && ..\mvnw.cmd spring-boot:run

# Terminal 2
cd inventory-service && ..\mvnw.cmd spring-boot:run

# Terminal 3
cd notification-service && ..\mvnw.cmd spring-boot:run
```

### 4. Probar
```bash
# Crear pedido exitoso
curl -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\": \"LAPTOP-001\", \"quantity\": 2, \"customerEmail\": \"juan@email.com\"}"

# Ver pedido (estado CONFIRMED)
curl http://localhost:8081/api/orders

# Ver inventario (stock reducido)
curl http://localhost:8082/api/inventory/LAPTOP-001

# Ver notificaciones generadas
curl http://localhost:8083/api/notifications
```

---

## 📖 Documentación
Toda la documentación detallada está en **README.md** e incluye:
- Qué son los microservicios (monolito vs microservicios)
- Qué es Apache Kafka (topics, producers, consumers, groups)
- Diagrama de arquitectura completo
- Paso a paso para ejecutar y probar
- Conceptos clave (Event-Driven, Serialización JSON, SAGA, etc.)
- Estructura del código explicada
- Diagrama de secuencia del flujo completo
- Glosario de términos
- Siguientes pasos para seguir aprendiendo
