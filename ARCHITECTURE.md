# 🏛️ Arquitectura Hexagonal + DDD + TDD — Microservicios con Kafka

## Estructura del Proyecto

Cada microservicio sigue la misma **Arquitectura Hexagonal** (Ports & Adapters) con **DDD**:

```
{service}/src/main/java/com/example/{service}/
│
├── domain/                          ← 🔴 NÚCLEO (sin dependencias de framework)
│   ├── model/                       ← Entidades de dominio con lógica de negocio
│   ├── port/
│   │   ├── input/                   ← Puertos de ENTRADA (Use Cases - interfaces)
│   │   └── output/                  ← Puertos de SALIDA (Repository, EventPublisher - interfaces)
│   └── exception/                   ← Excepciones de dominio
│
├── application/                     ← 🟡 ORQUESTACIÓN
│   └── service/                     ← Servicios que implementan los Use Cases
│
├── infrastructure/                  ← 🟢 ADAPTADORES (detalles técnicos)
│   ├── adapter/
│   │   ├── input/                   ← Adaptadores DRIVING (quién llama al sistema)
│   │   │   ├── rest/                ← Controllers REST
│   │   │   └── messaging/           ← Kafka Listeners
│   │   │       └── dto/             ← DTOs de mensajes Kafka (entrada)
│   │   └── output/                  ← Adaptadores DRIVEN (a quién llama el sistema)
│   │       ├── persistence/         ← Implementaciones de repositorios
│   │       ├── messaging/           ← Kafka Producers
│   │       │   └── dto/             ← DTOs de mensajes Kafka (salida)
│   │       └── email/               ← Envío de emails (solo notification-service)
│   └── config/                      ← Configuraciones Spring (Jackson, Kafka)
│
└── {Service}Application.java        ← Punto de entrada Spring Boot
```

## Principios Aplicados

### Hexagonal Architecture (Ports & Adapters)
- **El dominio NO conoce la infraestructura**: `Order` no sabe que existe Kafka, REST o un HashMap.
- **Los puertos definen contratos**: `OrderRepositoryPort` dice QUÉ necesita el dominio, no CÓMO.
- **Los adaptadores implementan los contratos**: `InMemoryOrderRepository` implementa `OrderRepositoryPort`.
- **Inversión de dependencias**: la infraestructura depende del dominio, NUNCA al revés.

### DDD (Domain-Driven Design)
- **Entidades ricas**: `Order` tiene `confirm()` y `reject()` con validación de transiciones.
- **Factory Methods**: `Order.create()` encapsula la creación con validaciones.
- **Value Objects**: `ReservationResult` en inventory-service.
- **Excepciones de dominio**: `InvalidOrderException`, `OrderNotFoundException`, etc.

### TDD (Test-Driven Development)
- **Tests de dominio**: Validan lógica pura sin framework (creación, transiciones, validaciones).
- **Tests de aplicación**: Mockean puertos de salida con Mockito, verifican orquestación.
- **Tests de infraestructura**: Validan que los adaptadores funcionan correctamente.

## Flujo de un Pedido

```
1. POST /api/orders
   └→ OrderRestController (adaptador driving REST)
      └→ CreateOrderUseCase.createOrder() (puerto de entrada)
         └→ OrderApplicationService (implementación)
            ├→ Order.create() (entidad de dominio - validaciones)
            ├→ OrderRepositoryPort.save() (puerto de salida → InMemoryOrderRepository)
            └→ OrderEventPublisherPort.publishOrderCreated() (puerto de salida → OrderKafkaEventPublisher)

2. Kafka topic "order-events"
   └→ OrderEventKafkaListener en inventory-service (adaptador driving messaging)
      └→ ProcessOrderUseCase.processOrder() (puerto de entrada)
         └→ InventoryApplicationService (implementación)
            ├→ InventoryItem.reserveStock() (lógica de dominio)
            ├→ InventoryRepositoryPort.save()
            └→ InventoryEventPublisherPort.publishInventoryResult()

3. Kafka topic "inventory-events"
   ├→ InventoryEventKafkaListener en order-service
   │  └→ UpdateOrderStatusUseCase → Order.confirm() / Order.reject()
   └→ InventoryEventKafkaListener en notification-service
      └→ NotifyInventoryResultUseCase → EmailSenderPort.sendEmail()
```

## Microservicios

| Servicio | Puerto | Responsabilidad |
|----------|--------|----------------|
| order-service | 8081 | Gestión de pedidos, publica `order-events` |
| inventory-service | 8082 | Gestión de stock, consume `order-events`, publica `inventory-events` |
| notification-service | 8083 | Notificaciones, consume ambos topics |

## Ejecución

```bash
# 1. Levantar Kafka
docker-compose up -d

# 2. Compilar y ejecutar tests
mvnw.cmd clean test

# 3. Arrancar cada servicio (en terminales separadas)
cd order-service && ..\mvnw.cmd spring-boot:run
cd inventory-service && ..\mvnw.cmd spring-boot:run
cd notification-service && ..\mvnw.cmd spring-boot:run

# 4. Crear un pedido
curl -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\":\"LAPTOP-001\",\"quantity\":2,\"customerEmail\":\"test@email.com\"}"
```

## Archivos pendientes de eliminar

Los archivos en los paquetes originales (`controller/`, `service/`, `model/`, `repository/`, `kafka/`, `event/`, `config/`) están marcados como `DEPRECATED` y deben eliminarse manualmente:

```
# En cada servicio, eliminar los directorios antiguos:
controller/
service/
model/
repository/
kafka/
event/
config/
```

