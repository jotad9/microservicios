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

**¿Por qué `OrderService` no llama a `inventoryClient()` como una función normal?**

`inventoryClient()` no es un método que tú invocas — es una "receta" que Spring ejecuta **una sola vez**, al arrancar la aplicación, para construir el bean. El objeto resultante se guarda en el contenedor de Spring y se inyecta automáticamente donde haga falta:

**How Spring wires it together:**

1. The app starts.
2. Spring runs `inventoryClient()` **once** → gets back a configured `RestClient`.
3. Spring stores it in the container under the name `"inventoryClient"`.
4. Spring sees that `OrderService` needs a `RestClient` in its constructor.
5. Since there's only **one** bean of type `RestClient`, Spring injects it there automatically — this is *"autowiring by type"*, the names don't need to match.
6. Inside `OrderService`, the `restClient` field now points to that same object.

Tú nunca escribes `inventoryClient()` en ningún otro sitio del código: pides un `RestClient` por constructor y Spring te entrega el que ya construyó. Es la base de la Inversión de Control (IoC).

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

### 🆚 Saga vs `@Transactional` — ¿por qué no basta con `@Transactional`?

La diferencia es de **alcance**: uno funciona dentro de una sola base de datos, el otro coordina varias.

**`@Transactional`:**

```java
@Transactional
public void transfer(Account from, Account to, BigDecimal amount) {
    from.debit(amount);   // UPDATE en la misma BD
    to.credit(amount);    // UPDATE en la misma BD
    // Si algo falla aquí → el gestor de transacciones de Spring hace
    // un ROLLBACK automático de TODO, porque las dos operaciones viven
    // en la MISMA base de datos y el mismo proceso.
}
```

Solo funciona cuando **todo el trabajo cabe en una única base de datos** gestionada por un único `DataSource`/`TransactionManager`. Es atomicidad real, garantizada por el motor de BD (ACID). Si algo falla, la base de datos deshace los cambios por ti — tú no escribes ningún código de "deshacer".

**Saga:** aquí `DebitCommand` va a `account-service` (su propia BD) y `CreditCommand` va a `ledger-service` (OTRA BD distinta, en OTRO proceso). No existe ningún `@Transactional` que pueda envolver ambas llamadas, porque **no hay una transacción de base de datos compartida entre dos microservicios** — cada uno tiene su propio `TransactionManager`, y no hay forma de hacer un `ROLLBACK` que alcance a los dos a la vez.

Por eso, cuando falla el paso 3 (`CreditTargetAccount`), el débito del paso 1 **ya se comprometió de verdad** en la BD de `account-service` — no hay vuelta atrás automática. La Saga soluciona esto enviando un comando NUEVO y explícito (`RefundCommand`) que deshace manualmente lo que ya se guardó. Eso es una "compensación", no un rollback.

**La tabla que resume la diferencia:**

| | `@Transactional` | Saga |
|---|---|---|
| **Alcance** | Una BD, un proceso | Varias BDs, varios servicios |
| **Atomicidad** | Real (ACID, garantizada por la BD) | No real — es **consistencia eventual** |
| **Cómo deshace un fallo** | `ROLLBACK` automático del motor de BD | Comandos de compensación escritos a mano (`RefundCommand`, `ReleaseReservedFunds`...) |
| **Cuándo se nota el fallo** | Antes de que nada se comprometa | Después — los pasos anteriores ya se guardaron de verdad |

**No son excluyentes, se usan JUNTOS a distinto nivel:** dentro de `account-service`, el método que procesa `DebitCommand` probablemente SÍ lleva su propio `@Transactional` — para garantizar que, DENTRO de ese único servicio, el UPDATE de saldo se hace de forma atómica. La Saga no reemplaza a `@Transactional`; opera un nivel por encima, coordinando varios `@Transactional` locales e independientes cuando el flujo cruza fronteras de microservicio.

**Frase para el entrevistador:**
> *"`@Transactional` me da atomicidad real, pero solo dentro de una base de datos. En cuanto el flujo de negocio cruza microservicios —cada uno con su propia BD— ya no hay una transacción distribuida real que pueda hacer rollback automático. Ahí es donde uso Saga: cada paso se compromete de verdad en su propio servicio (normalmente con su propio `@Transactional` local), y si un paso posterior falla, no deshago con un rollback sino con una compensación explícita que revierte el efecto del paso anterior."*

---

### 🧩 ¿Dónde vive `TransferSaga`? — el orquestador es un microservicio más

`TransferSaga` **no vive dentro de `account-service` ni de `ledger-service`**. Es su propio componente, normalmente desplegado como un microservicio independiente (algo así como `transfer-orchestrator-service` o `saga-service`). No tiene lógica de negocio propia (no sabe calcular intereses, ni validar IBANs) — su única responsabilidad es **coordinar la secuencia de pasos** enviando comandos y reaccionando a eventos de los demás.

Así que en el ejemplo de la Saga de transferencia hay realmente **3 microservicios en juego**:

```
┌──────────────────────────┐
│  transfer-orchestrator    │  ← TransferSaga vive AQUÍ (su propio servicio)
│  (Saga Manager)           │     No tiene BD de negocio, solo el estado de la saga
└──────────┬────────────────┘
           │ envía comandos / escucha eventos (vía Kafka o un CommandGateway)
     ┌─────┴─────┐
     ▼           ▼
┌──────────┐  ┌──────────┐
│ account- │  │ ledger-  │  ← cada uno con su propia BD y su propio @Transactional local
│ service  │  │ service  │
└──────────┘  └──────────┘
```

**Cuándo usarías este patrón (orquestación) en vez de otra cosa:**

1. **Cuando el flujo cruza 3 o más microservicios** — con 2 servicios, muchas veces te apañas con *choreography* (cada servicio escucha el evento del anterior y reacciona, sin un director central). Pero en cuanto metes un tercero (aquí: orquestador + account-service + ledger-service), la coreografía se vuelve difícil de seguir: nadie tiene una vista completa de "¿en qué paso está la transferencia X ahora mismo?". La orquestación centraliza eso en un solo sitio.

2. **Cuando necesitas trazabilidad y auditoría del flujo completo** — en banca esto es crítico. Con un orquestador, `TransferSaga` mantiene el estado de CADA transferencia (`transferId`) y puedes consultar en qué paso está, si falló, y qué compensación se ejecutó. Con coreografía pura, reconstruir eso significa rastrear eventos por todos los servicios.

3. **Cuando el orden de los pasos importa y puede cambiar** — si mañana necesitas añadir un paso de "verificación antifraude" ANTES del crédito, con orquestación solo tocas `TransferSaga`. Con coreografía, tendrías que tocar la lógica de reacción a eventos en varios servicios a la vez.

4. **Cuando necesitas timeouts y reintentos centralizados** — "si `ledger-service` no responde en 30 segundos, compensa automáticamente" es una regla que el orquestador puede aplicar de forma uniforme a toda la saga.

**Cuándo NO lo usarías (y preferirías choreography):** flujos simples de 2 pasos donde el acoplamiento de "un servicio reacciona directamente al evento del otro" es aceptable y no necesitas un componente adicional que mantener y desplegar — por ejemplo, `order-service` publica `OrderCreated` y `inventory-service` simplemente reacciona reservando stock, sin que nadie tenga que orquestar nada.

**Frase para el entrevistador:**
> *"Elegiría orquestación cuando el flujo involucra tres o más servicios, necesito visibilidad centralizada del estado de cada transacción distribuida, y el orden de los pasos es probable que cambie. El orquestador —en este caso `TransferSaga`— es un microservicio en sí mismo, separado de `account-service` y `ledger-service`, sin lógica de negocio propia: solo coordina comandos y reacciona a eventos. Para flujos de dos pasos y bajo acoplamiento, usaría choreography en su lugar."*

---

---


## 📌 Conceptos clave para mencionar en banca

- **Arquitectura Hexagonal** — separa dominio de infraestructura
- **CQRS** — modelos separados para lectura y escritura
- **Event Sourcing** — el estado se deriva de una secuencia de eventos
- **Saga** — transacciones distribuidas con compensación
- **Outbox Pattern** — atomicidad entre BD y Kafka (ver [`04_IDEMPOTENCIA.md`](./04_IDEMPOTENCIA.md))