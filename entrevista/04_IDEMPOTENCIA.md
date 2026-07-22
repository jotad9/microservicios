# 🔁 Idempotencia — El tema estrella en banca

> [← Volver al índice](./README.md)
>
> ⭐ **Este es el tema que más aparece en entrevistas de banca.** Domínalo completamente.

---

## ¿Qué es idempotencia y por qué es crítica?

**Definición:** Una operación idempotente ejecutada N veces produce el mismo resultado que ejecutada 1 vez.

```
F(x) = F(F(x)) = F(F(F(x))) ...
```

**¿Por qué ocurre el problema?**

```
Usuario pulsa "Comprar"
    → Frontend envía POST /v1/orders
        → Red lenta... timeout en el cliente (el servidor SÍ procesó el pedido)
    → Frontend muestra error "no se pudo conectar"
    → Usuario pulsa "Comprar" otra vez
        → Se crea un SEGUNDO pedido idéntico 💸💸
```

Esto pasa por:
- **Doble clic del usuario**
- **Timeout en el cliente** — el servidor procesó pero el cliente no lo supo
- **Retry automático** del navegador / API Gateway / Feign
- **Kafka redelivery** — el consumidor procesó pero falló antes del commit del offset

---

## Capa 1 — Idempotency Key en HTTP

**El cliente genera un UUID único por cada intento de operación:**

```javascript
// Frontend
async function comprar(carritoId) {
    const idempotencyKey = localStorage.getItem(`idem_${carritoId}`)
                        || crypto.randomUUID();
    localStorage.setItem(`idem_${carritoId}`, idempotencyKey);  // Guarda para reenvíos

    const response = await fetch('/v1/orders', {
        method: 'POST',
        headers: { 'Idempotency-Key': idempotencyKey },
        body: JSON.stringify({ carritoId })
    });

    if (response.ok) {
        localStorage.removeItem(`idem_${carritoId}`); // Limpia al éxito
    }
}
```

**El servidor intercepta con un filtro antes del controller:**

```
PRIMERA PETICIÓN (Key: "abc-123"):
  Filtro → Redis: ¿existe "abc-123"? → NO
  Filtro → Redis SET NX "abc-123" = "PROCESSING"  ← lock atómico
  Controller se ejecuta → genera respuesta
  Filtro intercepta la respuesta → la guarda en Redis con TTL 24h
  Devuelve 201 Created al cliente

SEGUNDA PETICIÓN (misma Key: "abc-123"):
  Filtro → Redis: ¿existe "abc-123"? → SÍ, aquí está la respuesta
  Devuelve 201 Created directamente
  El Controller NUNCA se ejecuta → no hay segundo pedido ✅
```

### El filtro completo:

```java
@Component
@Order(1)
public class IdempotencyFilter extends OncePerRequestFilter {

    @Autowired
    private RedisTemplate<String, CachedResponse> redis;

    @Override
    protected void doFilterInternal(HttpServletRequest req,
                                    HttpServletResponse res,
                                    FilterChain chain) throws IOException, ServletException {
        String key = req.getHeader("Idempotency-Key");

        if (key == null || req.getMethod().equals("GET")) {
            chain.doFilter(req, res);
            return;
        }

        // ¿Ya existe respuesta cacheada?
        CachedResponse cached = redis.opsForValue().get("idem:" + key);
        if (cached != null) {
            res.setStatus(cached.getStatusCode());
            res.setContentType("application/json");
            res.getWriter().write(cached.getBody());
            return;  // Controller no se ejecuta
        }

        // SET NX: atómico, evita race condition del doble clic simultáneo
        Boolean lockAcquired = redis.opsForValue()
            .setIfAbsent("idem:" + key, new CachedResponse(0, "PROCESSING", null),
                         Duration.ofSeconds(30));

        if (!Boolean.TRUE.equals(lockAcquired)) {
            res.setStatus(409);
            res.getWriter().write("{\"error\":\"Already processing\"}");
            return;
        }

        // Envuelve la respuesta para capturarla antes de enviarla
        ContentCachingResponseWrapper wrappedRes = new ContentCachingResponseWrapper(res);
        chain.doFilter(req, wrappedRes);  // ← Controller se ejecuta aquí

        // Guarda la respuesta en Redis
        String responseBody = new String(wrappedRes.getContentAsByteArray(), StandardCharsets.UTF_8);
        redis.opsForValue().set("idem:" + key,
            new CachedResponse(wrappedRes.getStatus(), responseBody, null),
            Duration.ofHours(24));

        wrappedRes.copyBodyToResponse();
    }
}
```

---

## La Race Condition del doble clic simultáneo

**El problema:** Dos peticiones llegan al mismo milisegundo, ambas pasan la comprobación `GET` porque Redis todavía no tiene nada → se crean DOS pedidos.

**La solución: `SET NX` (Set if Not eXists) — operación atómica de Redis:**

```java
// SET idem:abc-123 "PROCESSING" NX EX 30
// NX = solo guarda si NO existe — garantizado atómico en Redis
// EX 30 = expira en 30s si el proceso muere a mitad

Boolean acquired = redis.opsForValue()
    .setIfAbsent("idem:abc-123", "PROCESSING", Duration.ofSeconds(30));

// Thread A → true (adquirió el lock, procesa)
// Thread B → false (hay que responder 409 Conflict)
```

---

## ¿Por qué no usar `SELECT FOR UPDATE` en BD en lugar de Redis?

**Sí funciona, y es válida.** La diferencia es un trade-off:

| | `SELECT FOR UPDATE` (BD) | Redis `SET NX` |
|---|---|---|
| **Velocidad** | ms (BD) | µs (memoria) |
| **Contención** | Bloquea filas en BD → cuellos de botella con muchos hilos | Sin contención en BD |
| **Atomicidad** | Lock + lógica en la misma transacción ACID | Dos sistemas distintos |
| **Infraestructura** | Solo BD (ya la tienes) | Necesitas Redis aparte |
| **Cuándo usarlo** | Volumen bajo, sistema sin Redis | Alto volumen, K8s con muchos pods |

```java
// SELECT FOR UPDATE en JPA — perfectamente válido para volumen bajo
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT i FROM IdempotencyRecord i WHERE i.key = :key")
Optional<IdempotencyRecord> findByKeyWithLock(@Param("key") String key);
```

> 💬 **Frase para el entrevistador:** *"Para el doble clic, `SELECT FOR UPDATE` es perfectamente válido en un sistema interno con pocas TPS. Para una API pública con miles de peticiones simultáneas, prefiero Redis `SET NX` para no generar contención en la BD."*

---

## Capa 2 — Idempotencia en Kafka (evitar reprocesamiento)

**El problema:**
```
Consumidor recibe mensaje "pay_123"
    → Procesa el pago ✅
    → Actualiza BD ✅
    → Falla ANTES de commitear offset a Kafka ❌
Kafka reenvía "pay_123"
    → Se procesaría el pago por segunda vez 💸
```

**Solución — Guard en BD con PK constraint:**

```java
@KafkaListener(topics = "payment-commands")
@Transactional
public void consume(PaymentCommand command) {
    try {
        // PK constraint: si ya existe → DataIntegrityViolationException
        processedEventsRepo.insert(new ProcessedEvent(command.getPaymentId(), Instant.now()));
    } catch (DataIntegrityViolationException e) {
        log.warn("Duplicate Kafka message ignored: {}", command.getPaymentId());
        return;  // Ya procesado, ignorar silenciosamente
    }
    paymentService.process(command);
}
```

```sql
CREATE TABLE processed_kafka_events (
    event_id     VARCHAR(36) PRIMARY KEY,   -- PK garantiza atomicidad
    topic        VARCHAR(100),
    processed_at TIMESTAMP
);
```

---

## Capa 3 — Outbox Pattern + Debezium (la más robusta)

### El problema que resuelve:

```java
// ❌ SIN Outbox: si el pod muere entre los dos pasos...
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);               // ✅ guardado en BD
    // ← POD MUERE AQUÍ
    kafkaTemplate.send("payments", event);   // ❌ NUNCA se ejecuta
    // Resultado: pago en BD pero sin evento → inconsistencia total
}

// ✅ CON Outbox: un solo COMMIT atómico
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);
    outboxRepo.save(new OutboxEvent("PaymentProcessed", payment.getId(), jsonPayload));
    // COMMIT → los dos registros existen o ninguno
    // Debezium detecta el INSERT en outbox y publica en Kafka cuando pueda
}
```

### ¿Qué es Debezium?

**Debezium es infraestructura externa (no código Java).** Es un proceso que lee el log interno de transacciones de la BD (WAL de PostgreSQL / redo log de Oracle) y publica los cambios en Kafka automáticamente.

```
Tu app hace COMMIT
        │
        │  Transaction log de BD
        ▼
Debezium detecta INSERT en tabla OUTBOX
        │
        ▼
Publica en Kafka automáticamente
        │
Tu app NO hace kafkaTemplate.send() — Debezium lo hace por ti
```

**Configuración de Debezium (es solo un JSON, no código Java):**

```json
{
  "name": "outbox-connector",
  "config": {
    "connector.class": "io.debezium.connector.postgresql.PostgresConnector",
    "database.hostname": "postgres",
    "database.dbname": "payments_db",
    "table.include.list": "public.outbox_events",
    "transforms": "outbox",
    "transforms.outbox.type": "io.debezium.transforms.outbox.EventRouter"
  }
}
```

> **Analogía:** Debezium es como un empleado de correos que vigila un buzón (la tabla outbox). Cada vez que hay una carta (INSERT), la recoge y la envía (Kafka). Si cae y vuelve, lee todas las cartas pendientes. Las cartas nunca se pierden porque están en el buzón (BD).

### ¿Qué necesito instalar?

```yaml
# docker-compose.yml
services:
  postgres:
    image: postgres:15
    command: postgres -c wal_level=logical   # ← IMPRESCINDIBLE

  kafka:
    image: confluentinc/cp-kafka:7.5.0

  kafka-connect:                             # ← Aquí vive Debezium
    image: debezium/connect:2.5
    environment:
      BOOTSTRAP_SERVERS: kafka:9092
```

---

## ¿Qué necesito en mi microservicio Spring Boot para Redis?

```xml
<!-- pom.xml — una línea -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
```

```yaml
# application.yml
spring:
  data:
    redis:
      host: localhost
      port: 6379
```

**Eso es todo.** Redis corre como proceso externo (como PostgreSQL). Tu código usa `RedisTemplate` como cualquier bean de Spring.

---

## Guión completo para la entrevista

> *"La idempotencia es la garantía de que ejecutar la misma operación múltiples veces produce el mismo resultado que ejecutarla una sola vez. En banca es crítica porque los reintentos son inevitables."*

> *"Mi implementación tiene tres capas:"*

> **Capa HTTP:** *"El cliente genera un UUID v4 como `Idempotency-Key`. El servidor tiene un filtro con `OncePerRequestFilter` que comprueba Redis antes de llegar al controller. Si la key existe, devuelve la respuesta cacheada. Para la race condition del doble clic simultáneo, uso Redis `SET NX`, que es atómica."*

> **Capa Kafka:** *"Los consumidores pueden recibir el mismo mensaje dos veces por rebalance. Mi guard es una tabla `processed_kafka_events` con el event ID como Primary Key. Insertar un duplicado lanza una excepción de constraint que capturo y descarto."*

> **Capa Outbox:** *"Para la garantía más fuerte, el Outbox Pattern: escribo el pago y el evento pendiente en la misma transacción de BD. Debezium lee la tabla outbox y publica en Kafka. Si se publica dos veces, la guard del consumidor lo descarta."*

> ⭐ **Punto diferenciador:** *"La `Idempotency-Key` también sirve para trazabilidad regulatoria: puedes correlacionar todos los reintentos de una operación con un único ID. En banca esto es un requisito del Banco de España."*

