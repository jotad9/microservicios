# 🏗️ Arquitectura y Diseño de Microservicios

> [← Volver al índice](./README.md)

---

## Pregunta 1 — ¿Cómo diseñarías un microservicio de pagos desde cero?

**Separación de responsabilidades (Hexagonal / Ports & Adapters):**

```
payment-service/
├── domain/               → Entidades, value objects, reglas de negocio puras
│   ├── Payment.java
│   ├── PaymentStatus.java
│   └── PaymentDomainService.java
├── application/          → Casos de uso, orquestación, puertos
│   ├── ports/
│   │   ├── in/  (PaymentUseCase.java)
│   │   └── out/ (PaymentRepository.java, EventPublisher.java)
│   └── PaymentApplicationService.java
├── infrastructure/       → Adaptadores concretos (REST, DB, Kafka)
│   ├── rest/             → Controllers, DTOs, mappers
│   ├── persistence/      → JPA repositories, entidades ORM
│   └── messaging/        → Kafka producers/consumers
```

**Decisiones clave:**

| Decisión | Elección | Motivo |
|---|---|---|
| Contrato de API | OpenAPI 3.0 + versionado en path (`/v1/payments`) | Compatibilidad con consumidores existentes |
| Persistencia | Oracle (ACID) para movimientos + Redis para estado en vuelo | Transacciones financieras críticas |
| Comunicación saliente | Kafka para eventos de dominio (`PaymentCreated`, `PaymentSettled`) | Desacoplamiento de servicios downstream |
| Idempotencia | `idempotency-key` en cabecera HTTP + tabla `idempotency_keys` | Evitar pagos duplicados en reintentos |
| Seguridad | mTLS entre servicios + JWT para llamadas desde frontend | Doble capa: transporte + identidad |

**Flujo básico:**
```
Client → API Gateway → [payment-service]
                            ↓ valida + persiste (Oracle, estado PENDING)
                            ↓ publica PaymentInitiated → Kafka
                       [settlement-service] consume → actualiza saldo
                            ↓ publica PaymentSettled → Kafka
                       [notification-service] consume → avisa al cliente
```

---

## 🔄 Flujo completo del sistema — order-service en detalle

### 🗺️ Vista general del sistema

```
                    ┌─────────────────────────────────┐
                    │         ORDER-SERVICE            │
                    │                                  │
[Cliente] ─HTTP──▶ │  Controller                      │
                    │      │                           │
                    │      ▼                           │
                    │  CreateOrderUseCase (puerto)     │
                    │      │                           │
                    │      ▼                           │
                    │  OrderApplicationService         │
                    │      │                           │
                    │   ┌──┴──────────────────┐        │
                    │   │                     │        │
                    │   ▼                     ▼        │
                    │ Repository           EventPublisher│
                    │ Port (interfaz)     Port (interfaz)│
                    │   │                     │        │
                    └───┼─────────────────────┼────────┘
                        │                     │
                        ▼                     ▼
                    💾 Base de          📨 Kafka
                     Datos               Topic
                                          │
                              ┌───────────┴───────────┐
                              ▼                       ▼
                    inventory-service      notification-service
                    (reserva stock)        (envía email)
```

> Hay **dos flujos abiertos** en paralelo desde `OrderApplicationService.createOrder()`:
> uno hacia la base de datos y otro hacia Kafka. Son independientes.

---

### 📥 Flujo 1 — REST → Caso de Uso → Persistencia (Base de Datos)

```
HTTP POST /orders
      │
      ▼
OrderController  (Adaptador driving - REST)
      │  llama al puerto de entrada
      ▼
CreateOrderUseCase  (interfaz/puerto de entrada)
      │  implementado por
      ▼
OrderApplicationService.createOrder()
      │
      │  orderRepository.save(order)
      ▼
OrderRepositoryPort  (interfaz - puerto de salida)
      │  implementado por
      ▼
OrderRepositoryAdapter  (Adaptador driven - JPA)
      │  convierte Order → OrderEntity
      ▼
JpaRepository / Spring Data
      │
      ▼
💾 BASE DE DATOS (H2 / PostgreSQL)
```

**¿Qué hace `orderRepository.save(order)`?**

Llama al puerto de salida `OrderRepositoryPort` (una interfaz). Spring inyecta en tiempo
de ejecución el adaptador concreto (en desarrollo: `InMemoryOrderRepository`; en
producción: `JpaOrderRepositoryAdapter`). El dominio no sabe nada de JPA ni de SQL.

**¿Cómo sería el flujo con una BD real?**

```
OrderApplicationService
        │
        │  orderRepository.save(order)  ← llama al puerto (interfaz)
        ▼
OrderRepositoryPort (interfaz)
        │  Spring inyecta el adaptador JPA
        ▼
JpaOrderRepositoryAdapter
        │
        ├─ 1. Order (dominio) ──▶ OrderEntity (JPA)   [mapper]
        │
        ├─ 2. jpaRepo.save(entity) ──▶ Spring genera:
        │      INSERT INTO orders (id, product_id, quantity...) VALUES (...)
        │
        └─ 3. devuelve Order (dominio) limpio
```

**Dos implementaciones del mismo puerto (intercambiables sin tocar el dominio):**

```
OrderRepositoryPort (interfaz)
           │
┌──────────┴────────────┐
▼                        ▼
InMemoryOrderRepository      JpaOrderRepositoryAdapter
(desarrollo/tests)            (producción con BD real)
```

> `Order` es un objeto de dominio puro — no tiene anotaciones JPA (`@Entity`, `@Table`, etc.).
> El adaptador JPA lo convierte a `OrderEntity` (que sí tiene esas anotaciones) antes de persistir,
> y lo convierte de vuelta a `Order` al leer. Esto mantiene el dominio limpio e independiente.

---

### 📤 Flujo 2 — Evento de dominio → Kafka → Servicios consumidores

```
OrderApplicationService.createOrder()
      │
      │  orderEventPublisher.publishOrderCreated(order)
      ▼
OrderEventPublisherPort  (interfaz - puerto de salida)
      │  implementado por
      ▼
KafkaOrderEventPublisher  (Adaptador driven - Kafka)
      │  serializa Order → OrderCreatedEvent (JSON)
      ▼
KafkaTemplate.send("order-events", event)
      │
      ▼
📨 KAFKA (topic: order-events)
      │
      ├──▶ inventory-service  (consume el evento → reserva stock)
      │
      └──▶ notification-service  (consume el evento → envía email)
```

> Una vez que el mensaje llega al topic de Kafka, **múltiples servicios pueden consumirlo
> de forma independiente y en paralelo**, sin que `order-service` sepa nada de ellos.
> Esto es el desacoplamiento que ofrece la mensajería asíncrona.

---


## Pregunta 2 — ¿Cuándo comunicación síncrona (REST) vs. asíncrona (Kafka)?

| Criterio | Síncrona (REST/gRPC) | Asíncrona (Kafka) |
|---|---|---|
| ¿Necesitas respuesta inmediata? | ✅ Sí | ❌ No aplica |
| ¿El emisor depende del resultado? | ✅ Sí | ❌ No |
| ¿Alta disponibilidad sin acoplamiento? | ❌ Frágil | ✅ Ideal |
| ¿Múltiples consumidores del mismo evento? | ❌ Ineficiente | ✅ Natural con topics |
| ¿Auditoría y replay de eventos? | ❌ Difícil | ✅ Kafka retiene historial |

**Ejemplo real (order-service / inventory-service / notification-service):**

```java
// Síncrono: necesito saber si hay stock AHORA para confirmar o rechazar
ResponseEntity<StockResponse> stock = inventoryClient.checkStock(itemId);
if (!stock.getBody().isAvailable()) throw new InsufficientStockException();

// Asíncrono: la notificación puede llegar con slight delay, no es crítico
kafkaTemplate.send("order-events", new OrderCreatedEvent(orderId));
```

---

## Pregunta 3 — ¿Cómo implementar cada mecanismo? RestClient, JMS y CompletableFuture

### 🌐 **RestClient** (comunicación síncrona)

RestClient es el cliente HTTP moderno de Spring 6+ (reemplaza a `RestTemplate`).

```java
// Configuración
@Bean
public RestClient inventoryClient() {
    return RestClient.builder()
        .baseUrl("http://inventory-service")
        .defaultHeader("Content-Type", "application/json")
        .build();
}

// Uso en servicio
@Service
public class OrderService {
    private final RestClient restClient;

    public StockResponse checkStock(String itemId) {
        return restClient.get()
            .uri("/api/stock/{id}", itemId)
            .retrieve()
            .body(StockResponse.class);
    }

    public OrderResponse createOrder(OrderRequest request) {
        return restClient.post()
            .uri("/api/orders")
            .body(request)
            .retrieve()
            .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                throw new BusinessException("Error al crear orden");
            })
            .body(OrderResponse.class);
    }
}
```

**Cuándo usarlo:** necesitas respuesta inmediata y el flujo depende del resultado (validar stock antes de confirmar orden).

---

### 📨 **JMS** (Java Message Service — comunicación asíncrona)

JMS es el estándar Java para mensajería persistente. Brokers: **ActiveMQ**, **IBM MQ** (muy común en banca).

**Dependencia:**
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-activemq</artifactId>
</dependency>
```

**Configuración:**
```yaml
spring:
  activemq:
    broker-url: tcp://localhost:61616
    user: admin
    password: admin
```

**Producer — enviar mensaje:**
```java
@Service
public class OrderEventPublisher {
    private final JmsTemplate jmsTemplate;

    // Point-to-Point (Queue) — solo un consumidor procesa el mensaje
    public void publishOrderCreated(OrderCreatedEvent event) {
        jmsTemplate.convertAndSend("order.created.queue", event);
    }

    // Publish-Subscribe (Topic) — múltiples consumidores reciben el mensaje
    public void publishOrderBroadcast(OrderCreatedEvent event) {
        jmsTemplate.convertAndSend("order.created.topic", event);
    }
}
```

**Consumer — recibir mensaje:**
```java
@Service
public class InventoryService {

    @JmsListener(destination = "order.created.queue")
    public void onOrderCreated(OrderCreatedEvent event) {
        reserveStock(event.getProductId(), event.getQuantity());
    }

    // Con manejo de errores y Dead Letter Queue (DLQ)
    @JmsListener(destination = "order.created.queue",
                 containerFactory = "jmsListenerContainerFactory")
    public void onOrderCreatedSafe(Message<OrderCreatedEvent> message) {
        try {
            OrderCreatedEvent event = message.getPayload();
            reserveStock(event.getProductId(), event.getQuantity());
        } catch (Exception e) {
            // Si falla N veces, ActiveMQ mueve a DLQ automáticamente
            throw new RuntimeException("Fallo procesando orden", e);
        }
    }
}
```

**Configuración avanzada (transaccional):**
```java
@Configuration
@EnableJms
public class JmsConfig {

    @Bean
    public JmsListenerContainerFactory<?> jmsListenerContainerFactory(
            ConnectionFactory factory) {
        DefaultJmsListenerContainerFactory cf = new DefaultJmsListenerContainerFactory();
        cf.setConnectionFactory(factory);
        cf.setSessionTransacted(true);       // transacciones JMS
        cf.setConcurrency("3-10");           // min 3, max 10 consumers
        cf.setErrorHandler(t -> log.error("Error JMS", t));
        return cf;
    }
}
```

**Cuándo usarlo:** procesos que pueden fallar y reintentar (notificaciones, auditoría). En banca, JMS con IBM MQ es estándar por la **garantía de entrega**.

---

### ⚡ **CompletableFuture** (llamadas asíncronas en paralelo)

`CompletableFuture` permite ejecutar varias llamadas REST en paralelo sin bloqueo.

```java
@Service
public class OrderApplicationService {
    private final RestClient inventoryClient;
    private final RestClient pricingClient;

    // Llamadas en paralelo — no espera una para empezar la otra
    public OrderSummary buildOrderSummary(String productId) {

        CompletableFuture<StockResponse> stockFuture = CompletableFuture
            .supplyAsync(() -> inventoryClient.get()
                .uri("/stock/{id}", productId)
                .retrieve()
                .body(StockResponse.class));

        CompletableFuture<PriceResponse> priceFuture = CompletableFuture
            .supplyAsync(() -> pricingClient.get()
                .uri("/price/{id}", productId)
                .retrieve()
                .body(PriceResponse.class));

        // Espera ambas y combina el resultado
        return CompletableFuture.allOf(stockFuture, priceFuture)
            .thenApply(v -> new OrderSummary(
                stockFuture.join(),
                priceFuture.join()
            ))
            .exceptionally(ex -> {
                throw new ServiceUnavailableException("Error en servicios", ex);
            })
            .join();
    }

    // Encadenamiento: cuando A termina, ejecuta B
    public void processOrder(Order order) {
        CompletableFuture.supplyAsync(() -> validateOrder(order))
            .thenApply(validated -> saveOrder(validated))
            .thenAccept(saved -> publishEvent(saved))
            .exceptionally(ex -> {
                log.error("Fallo en pipeline de orden", ex);
                return null;
            });
    }
}
```

**Cuándo usarlo:** varias llamadas REST independientes. Útil para reducir latencia cuando necesitas múltiples datos en paralelo.

---

### 📊 Cuadro comparativo

| | RestClient | JMS | CompletableFuture |
|---|---|---|---|
| **Tipo** | Síncrono | Asíncrono | Asíncrono/Paralelo |
| **Acoplamiento** | Alto | Bajo | Medio |
| **Garantía entrega** | No | ✅ Sí (persistente) | No |
| **Caso de uso** | Respuesta inmediata | Procesos background | Múltiples llamadas paralelas |
| **Ejemplo** | Validar stock antes de confirmar | Notificar por email | Stock + precio simultáneos |
| **Disponibilidad** | Servicio destino debe estar UP | ✅ Resiliente a caídas | Servicio destino debe estar UP |

---

## Pregunta 4 — 5 microservicios necesitan el estado de una cuenta. ¿Cómo evitas acoplamiento?

**Solución: Event-Driven con réplica local (CQRS read model)**

```
[account-service] → publica → Kafka topic: "account-events"
                                     ↓
              ┌──────────┬──────────┬──────────┬──────────┐
         [payment]  [loans]  [cards]  [fraud]  [report]
         (cada uno mantiene su propia copia local del estado relevante)
```

**Principios:**
1. **Single Source of Truth**: `account-service` es el único que escribe el estado.
2. **Réplica local**: cada servicio guarda solo los campos que necesita en su propia BD.
3. **Consistencia eventual**: aceptable para saldo visible; para transacciones críticas → Saga.
4. **Schema Registry (Avro)**: garantiza que el contrato del evento no rompe silenciosamente.

```java
// account-service publica
AccountBalanceUpdatedEvent event = AccountBalanceUpdatedEvent.builder()
    .accountId(account.getId())
    .newBalance(account.getBalance())
    .currency(account.getCurrency())
    .timestamp(Instant.now())
    .version(account.getVersion())   // Optimistic locking
    .build();
kafkaTemplate.send("account-events", event);

// fraud-service consume y mantiene su réplica
@KafkaListener(topics = "account-events")
public void onAccountBalanceUpdated(AccountBalanceUpdatedEvent event) {
    fraudRiskCache.updateBalance(event.getAccountId(), event.getNewBalance());
}
```

---

## Pregunta 5 — ¿Qué es el patrón Saga y cuándo lo usarías?

**Saga** gestiona transacciones distribuidas largas divididas en pasos locales, donde cada paso tiene su **transacción compensatoria** en caso de fallo.

### Dos variantes:

| | Choreography | Orchestration |
|---|---|---|
| Control | Eventos reactivos entre servicios | Un orquestador central (Saga Manager) |
| Acoplamiento | Bajo | Medio |
| Visibilidad | Difícil de trazar | Clara |
| Recomendado para | Flujos simples (2-3 pasos) | Flujos complejos **(banca)** |

### Saga de transferencia — flujo con fallo:

```
[transfer-orchestrator]
        ↓ 1. DebitSourceAccount       → [account-service]  ✅ OK
        ↓ 2. ReserveFunds             → [ledger-service]   ✅ OK
        ↓ 3. CreditTargetAccount      → [account-service]  ❌ FALLO
              ↓ COMPENSACIÓN AUTOMÁTICA
        ↑ 3. ReleaseReservedFunds     → [ledger-service]   ↩️
        ↑ 4. CreditSourceAccount      → [account-service]  ↩️ (rollback)
```

```java
@SagaOrchestrator
public class TransferSaga {

    @StartSaga
    @SagaEventHandler(associationProperty = "transferId")
    public void on(TransferInitiatedEvent event) {
        commandGateway.send(new DebitCommand(event.getSourceAccount(), event.getAmount()));
    }

    @SagaEventHandler(associationProperty = "transferId")
    public void on(DebitSucceededEvent event) {
        commandGateway.send(new CreditCommand(event.getTargetAccount(), event.getAmount()));
    }

    @SagaEventHandler(associationProperty = "transferId")
    public void on(CreditFailedEvent event) {
        // Compensación: devolver el dinero debitado
        commandGateway.send(new RefundCommand(event.getSourceAccount(), event.getAmount()));
    }
}
```

> 💬 **Para el entrevistador:** *"La Saga garantiza que en un flujo distribuido de transferencia bancaria, si cualquier paso falla, los pasos anteriores se compensan automáticamente. El dinero nunca desaparece — o la transferencia completa tiene éxito, o todas las partes vuelven a su estado original."*

---

---


## 📌 Conceptos clave para mencionar en banca

- **Arquitectura Hexagonal** — separa dominio de infraestructura
- **CQRS** — modelos separados para lectura y escritura
- **Event Sourcing** — el estado se deriva de una secuencia de eventos
- **Saga** — transacciones distribuidas con compensación
- **Outbox Pattern** — atomicidad entre BD y Kafka (ver [`04_IDEMPOTENCIA.md`](./04_IDEMPOTENCIA.md))

