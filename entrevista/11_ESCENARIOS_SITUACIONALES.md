# 🎯 Escenarios Situacionales — "¿Qué pasaría si...?"

> [← Volver al índice](./README.md)
>
> ⭐ **Este es el archivo más importante para la entrevista.** Los managers técnicos senior usan estos escenarios para ver si piensas en sistemas reales, no solo en teoría.

---

## La estructura que siempre funciona

```
1. "Si el código está mal, lo que pasaría es..."   → el efecto dominó concreto
2. "Si el código está bien, el sistema lo maneja..." → qué patrón/mecanismo actúa
3. "Lo detectaríamos con..."                        → métricas, alertas, logs
4. "Para evitarlo en el futuro..."                  → test, configuración, post-mortem
```

---

## 🔴 Escenario 1 — El microservicio B no responde

> *"El order-service llama por REST al inventory-service para validar stock. El inventory-service no responde. ¿Qué pasa?"*

### ❌ Sin Circuit Breaker:
```
Cada request al order-service → hilo bloqueado esperando al inventory-service
200 requests simultáneos → 200 hilos bloqueados → pool de Tomcat agotado
→ order-service también se cae aunque ÉL no tiene ningún problema
→ EFECTO DOMINÓ: un servicio externo caído tumba todo el sistema
```

### ✅ Con Resilience4j:
```
inventory-service no responde → TimeLimiter corta a los 2s → hilo liberado
Circuit Breaker registra el fallo
Si supera el 50% de fallos → circuito ABRE
Siguientes requests → fallback INMEDIATO (sin llamar a inventory-service)
order-service sigue funcionando → inventory-service puede recuperarse sin presión
```

```java
@CircuitBreaker(name = "inventoryService", fallbackMethod = "fallbackStock")
@TimeLimiter(name = "inventoryService")
public CompletableFuture<StockResponse> checkStock(String itemId) {
    return CompletableFuture.supplyAsync(() -> inventoryClient.checkStock(itemId));
}

public CompletableFuture<StockResponse> fallbackStock(String itemId, Exception ex) {
    log.warn("Inventory service unavailable for item {}", itemId);
    return CompletableFuture.completedFuture(StockResponse.optimisticallyApproved(itemId));
}
```

---

## 🔴 Escenario 2 — Consumidor Kafka falla al procesar el mensaje

> *"El order-service publica un evento OrderCreated. El inventory-service falla al actualizar el stock. ¿Qué pasa?"*

### ❌ Sin DLT configurado:
```
Opción A: ignora el error y commitea offset → mensaje PERDIDO para siempre 💀
Opción B: no commitea y reintenta infinito → bloquea TODA la partición 💀
```

### ✅ Con DefaultErrorHandler + DLT:
```
Intento 1 → falla → espera 1s
Intento 2 → falla → espera 2s
Intento 3 → falla → espera 4s
Intento 4 → falla → espera 8s
Se agotan reintentos → mensaje va a "order-events.DLT"
Offset se commitea → los demás mensajes siguen fluyendo ✅
Consumer del DLT → guarda en BD + alerta al equipo on-call
```

Ver configuración completa en [`03_KAFKA_MENSAJERIA.md`](./03_KAFKA_MENSAJERIA.md)

---

## 🔴 Escenario 3 — El pod muere a mitad de un pago

> *"El payment-service guarda el pago en BD y justo antes de publicar en Kafka el pod de Kubernetes se reinicia. ¿Qué pasa?"*

### ❌ Sin Outbox Pattern:
```java
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);          // ✅ guardado en BD
    // ← POD MUERE AQUÍ
    kafkaTemplate.send("payments", event); // ❌ NUNCA se ejecuta
}
// Resultado: pago en BD pero sin evento → inconsistencia total
// El dinero está "congelado" en PENDING para siempre
```

### ✅ Con Outbox Pattern:
```java
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);
    outboxRepo.save(new OutboxEvent("PaymentProcessed", payment.getId(), jsonPayload));
    // COMMIT atómico: los dos o ninguno
}
// Debezium detecta el INSERT en outbox cuando el pod arranca
// y publica en Kafka → el sistema recupera la consistencia automáticamente
```

Ver Outbox + Debezium en detalle en [`04_IDEMPOTENCIA.md`](./04_IDEMPOTENCIA.md)

---

## 🔴 Escenario 3b — Microservicio escala horizontalmente en K8s, ¿quién lee el mensaje de Kafka?

> *"El order-service publica un mensaje en Kafka. El inventory-service tiene 3 pods corriendo en Kubernetes (escalado horizontal). ¿Los 3 pods leen el mensaje? ¿Cómo se asegura de que solo uno lo procese?"*

### La respuesta corta: el **Consumer Group ID**

Cuando varios pods del mismo microservicio se suscriben a Kafka, todos deben usar el **mismo `group-id`**. Kafka garantiza que **cada mensaje de una partición lo lee exactamente un pod del grupo**.

```
Topic: order-events  (3 particiones)

Pod 1 (inventory-service) ─── Partición 0  ✅ lee solo esta
Pod 2 (inventory-service) ─── Partición 1  ✅ lee solo esta
Pod 3 (inventory-service) ─── Partición 2  ✅ lee solo esta

→ El mensaje va a UNA partición → lo lee UN solo pod ✅
→ Los otros dos pods NO ven ese mensaje ✅
```

### ¿Dónde se configura el Group ID?

**Opción 1 — En `application.properties` del microservicio:**
```properties
# inventory-service/src/main/resources/application.properties
spring.kafka.consumer.group-id=inventory-service-group
spring.kafka.consumer.bootstrap-servers=kafka:9092
spring.kafka.consumer.auto-offset-reset=earliest
```

**Opción 2 — En la anotación `@KafkaListener` (sobreescribe el de properties):**
```java
@KafkaListener(
    topics = "order-events",
    groupId = "inventory-service-group"   // ← aquí
)
public void consume(OrderCreatedEvent event) {
    inventoryService.decreaseStock(event.getItemId(), event.getQuantity());
}
```

**Opción 3 — En Kubernetes, como variable de entorno (lo más limpio en producción):**
```yaml
# k8s/base/inventory-service.yaml
spec:
  containers:
    - name: inventory-service
      env:
        - name: SPRING_KAFKA_CONSUMER_GROUP_ID
          value: "inventory-service-group"   # ← K8s inyecta la variable al pod
        - name: SPRING_KAFKA_BOOTSTRAP_SERVERS
          value: "kafka:9092"
```
> Spring Boot mapea automáticamente `SPRING_KAFKA_CONSUMER_GROUP_ID` → `spring.kafka.consumer.group-id` ✅  
> Sin tocar el código ni recompilar — puro config en K8s.

---

### ¿Qué pasa si un microservicio diferente también quiere leer el mismo mensaje?

```
Topic: order-events

Group: inventory-service-group    → Pod A1, A2, A3  (cada mensaje lo lee 1 pod de este grupo)
Group: notification-service-group → Pod B1, B2      (los MISMOS mensajes, independiente)

→ Kafka "reparte" los mensajes dentro de cada grupo por separado
→ inventory-service Y notification-service reciben TODOS los mensajes ✅
→ Pero dentro de cada servicio, solo UNO de sus pods lo procesa ✅
```

Esto es el **fan-out por consumer groups** — cada microservicio tiene su propio grupo con su propio offset independiente.

---

### ¿Qué pasa si hay más pods que particiones?

```
Topic: order-events  (3 particiones)
Pods del inventory-service: 5 (por HPA)

Pod 1 → Partición 0
Pod 2 → Partición 1
Pod 3 → Partición 2
Pod 4 → SIN PARTICIÓN ASIGNADA → idle (no hace nada) ⚠️
Pod 5 → SIN PARTICIÓN ASIGNADA → idle (no hace nada) ⚠️
```

> **Regla de oro:** el número de particiones del topic marca el **máximo paralelismo real**. Si esperas escalar a 10 pods, crea el topic con al menos 10 particiones desde el principio — no se pueden reducir fácilmente después.

---

### 📌 Resumen para decirle al entrevistador

> *"Cuando el inventory-service escala a 3 pods en Kubernetes, los tres usan el mismo `group-id` en Kafka. Kafka asigna cada partición a un único pod del grupo —es el mecanismo de consumer group—, así que cada mensaje lo lee exactamente un pod. Si tengo 3 pods y 3 particiones, el paralelismo es perfecto: uno por partición. Si escalo a más pods que particiones, los pods extra quedan idle porque Kafka no puede asignarles nada. Por eso es importante definir el número de particiones pensando en el escalado máximo esperado. El group-id lo configuro en `application.properties` o como variable de entorno en el manifiesto de K8s, para no hardcodearlo en el código."*

---

## 🔴 Escenario 4 — Dos pods procesan el mismo mensaje de Kafka

> *"Tienes 3 pods del inventory-service. ¿Puede el mismo mensaje ser procesado por dos pods?"*

**En condiciones normales: NO.** Kafka garantiza que cada partición es consumida por un solo pod del grupo.

**Pero SÍ ocurre en estos casos:**
```
Rebalance: Pod 1 tarda mucho → max.poll.interval.ms expira → Kafka cree que murió
           Partición reasignada a Pod 2 → ambos acaban procesando el mismo mensaje

Pod muere: Pod 1 procesa ✅ pero muere antes de commitear offset ❌
           Kafka reenvía al Pod 2 → doble procesamiento
```

**Solución: guard de idempotencia en el consumidor:**
```java
@KafkaListener(topics = "order-events")
@Transactional
public void consume(OrderCreatedEvent event) {
    try {
        processedEventsRepo.insert(new ProcessedEvent(event.getEventId(), Instant.now()));
    } catch (DataIntegrityViolationException e) {
        log.warn("Duplicate event ignored: {}", event.getEventId());
        return;
    }
    inventoryService.decreaseStock(event.getItemId(), event.getQuantity());
}
```

---

## 🔴 Escenario 5 — La BD cae durante una transferencia bancaria

> *"El payment-service debita la cuenta origen, pero al abonar en la cuenta destino la BD devuelve un error. ¿Qué pasa con el dinero?"*

### ❌ Sin Saga:
```
Débito cuenta origen: -1000€  ✅ COMMIT en BD
Abono cuenta destino: +1000€  ❌ ERROR de BD

Resultado:
  Cuenta origen: -1000€ (el dinero se fue)
  Cuenta destino: +0€   (el dinero no llegó)
  1000€ DESAPARECIDOS del sistema ← catástrofe regulatoria
```

### ✅ Con Saga + compensación:
```
Paso 1: DebitSourceAccount (-1000€)  → OK ✅
Paso 2: CreditTargetAccount (+1000€) → FALLO ❌

COMPENSACIÓN AUTOMÁTICA:
Paso 2C: RefundSourceAccount (+1000€ devueltos al origen) → ✅

Resultado: saldos intactos, cliente notificado del fallo
```

```java
@SagaEventHandler(associationProperty = "transferId")
public void on(TargetAccountCreditFailedEvent event) {
    // Compensación: devolver el dinero debitado
    commandGateway.send(new RefundSourceAccountCommand(
        event.getSourceAccountId(), event.getAmount(), event.getTransferId()));
}
```

---

## 🔴 Escenario 6 — 10x el tráfico habitual de golpe (Black Friday)

> *"A las 00:00 llegan 50.000 TPS en lugar de las 5.000 habituales. ¿Qué pasa?"*

### ❌ Sin diseño para escala:
```
50k TPS → Oracle admite 300 conexiones → HikariCP agotado → 500 a todos los clientes
Sistema caído en el día más importante del año
```

### ✅ Con diseño defensivo:
```
API Gateway: Rate limiting → exceso recibe 429 con Retry-After
                    ↓
          10k TPS llegan al payment-service
                    ↓
Kubernetes HPA: CPU > 70% → escala de 10 a 30 pods (tarda ~60s)
                    ↓
Durante esos 60s: Kafka actúa como buffer (soporta millones de mensajes)
                    ↓
Bulkhead: max 15 conexiones por pod × 30 pods = 450 conexiones → Oracle aguanta
```

```yaml
# Rate limiting en API Gateway
spring:
  cloud:
    gateway:
      routes:
        - filters:
            - name: RequestRateLimiter
              args:
                redis-rate-limiter.replenishRate: 10000
                redis-rate-limiter.burstCapacity: 15000

# HPA en Kubernetes
spec:
  minReplicas: 5
  maxReplicas: 50
  metrics:
    - type: Resource
      resource:
        name: cpu
        target:
          averageUtilization: 70
```

---

## 🔴 Escenario 7 — Mensajes XML SEPA empiezan a fallar validación

> *"Llevan 2 horas llegando mensajes pain.001 de un cliente corporativo. De repente los últimos 50 fallan la validación XSD. ¿Qué haces?"*

```
PASO 1 — Detectar (automático):
  Alerta Grafana: xml_validation_errors > umbral
  Log: "ERROR line 23: Value 'EUR2' is not valid for Ccy attribute"

PASO 2 — Contener:
  Los mensajes rechazados → guardados en FAILED_VALIDATIONS (BD)
  NO han entrado al sistema → datos financieros intactos ✅
  NO publicados en Kafka → servicios downstream no afectados ✅

PASO 3 — Causa raíz:
  El cliente migró de SAP 4.6 a SAP S/4HANA
  El nuevo SAP genera "EUR2" en vez de "EUR"
  → Breaking change sin avisar

PASO 4 — Solución:
  Opción A: pedir al cliente que corrija y reenvíe
  Opción B: normalizar en integration-gateway (con cautela: un mapeo incorrecto = dinero mal enviado)

PASO 5 — Reprocesar:
  Los 50 mensajes están en FAILED_VALIDATIONS
  Una vez resuelto → reprocesarlos desde backoffice
  → Nadie pierde ningún pago
```

---

## 🔴 Escenario 8 — Deploy rompe algo en producción

> *"Acabas de desplegar v2.1.0. A los 5 minutos el error rate sube del 0.1% al 15%. ¿Qué haces?"*

```
00:05 → Alerta: error_rate > 5%
00:06 → Diagnóstico: NullPointerException en PaymentMapper para pagos en USD
00:07 → DECISIÓN: rollback (30s) vs hotfix (30min) → ROLLBACK

kubectl rollout undo deployment/payment-service -n banking

00:09 → error_rate vuelve a 0.1% ✅
00:10 → Comunicar: "Rollback completado, sistema estable"

POST-MORTEM:
  Añadir test: shouldHandleUsdPayments() ← el test que faltaba
  Fix + test verde → PR → canary deploy al 5% del tráfico primero
```

---

## 🔴 Escenario 9 — Dos usuarios compran el último artículo

> *"Solo queda 1 unidad. Dos usuarios pulsan 'Comprar' al mismo tiempo. ¿Pueden comprar los dos?"*

### ❌ Sin control de concurrencia → overselling:
```java
// Thread A lee: stock = 1
// Thread B lee: stock = 1  ← los dos leen el mismo valor
// Thread A guarda stock = 0
// Thread B guarda stock = 0
// Resultado: dos ventas con stock = 0 💸
```

### ✅ Con Optimistic Locking:
```java
@Entity
public class Item {
    @Version
    private Long version;  // Columna "version" en BD
}

// JPA genera: UPDATE items SET stock=0, version=6 WHERE id=? AND version=5
// Thread A → éxito, version pasa a 6
// Thread B → WHERE version=5 ya no existe → OptimisticLockException → "Artículo agotado"
```

### ✅ Con Pessimistic Locking (para flash sales con alta contención):
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)  // SELECT ... FOR UPDATE
@Query("SELECT i FROM Item i WHERE i.id = :id")
Optional<Item> findByIdWithLock(@Param("id") String id);
// Thread B espera bloqueado hasta que Thread A libera el lock
// Thread B lee stock = 0 → rechaza
```

---

## 🔴 Escenario 10 — JWT del usuario expira a mitad de una operación

> *"Un usuario hace una transferencia larga. Su JWT expira mientras el payment-service llama al account-service. ¿Qué pasa?"*

### ❌ Si propagas el JWT del usuario entre microservicios:
```
JWT expira → account-service devuelve 401
payment-service no sabe qué hacer → la transferencia queda incompleta
```

### ✅ Separando autenticación del usuario de la comunicación interna:
```
API Gateway valida el JWT del usuario → extrae userId → lo propaga como header X-User-Id
Los microservicios internos se comunican con sus propios tokens de servicio (client_credentials)
→ Si el JWT del usuario expira, no afecta a la comunicación interna
→ La transferencia se completa correctamente
```

```java
// API Gateway: valida UNA SOLA VEZ y propaga como header interno
ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
    .header("X-User-Id", claims.getUserId())
    .build();

// Microservicios internos usan su propio token de servicio, independiente del usuario
@Bean
public RequestInterceptor serviceTokenInterceptor(OAuth2AuthorizedClientManager manager) {
    return template -> {
        OAuth2AccessToken token = manager.authorize(
            OAuth2AuthorizeRequest
                .withClientRegistrationId("payment-service")
                .principal("payment-service")
                .build()
        ).getAccessToken();
        template.header("Authorization", "Bearer " + token.getTokenValue());
    };
}
```

---

## 📋 Resumen — Qué patrón resuelve cada escenario

| Escenario | Patrón / Solución |
|---|---|
| Servicio B no responde | Circuit Breaker + TimeLimiter + fallback |
| Consumidor Kafka falla | DLT + retry con backoff exponencial |
| Pod muere a mitad del pago | Outbox Pattern + Debezium |
| Dos pods procesan el mismo mensaje | Guard de idempotencia en consumidor (PK constraint) |
| BD cae durante transferencia | Saga con transacciones compensatorias |
| 10x tráfico de golpe | Rate limiting + HPA + Kafka como buffer + Bulkhead |
| XML SEPA empieza a fallar | FAILED_VALIDATIONS table + backoffice para reprocesar |
| Deploy rompe producción | `kubectl rollout undo` + canary en el próximo intento |
| Dos usuarios compran lo último | Optimistic/Pessimistic Locking |
| JWT expira a mitad | Comunicación interna con service tokens, no con el JWT del usuario |
| Usuario pulsa "Pagar" dos veces | Idempotency Key + Redis SET NX (atómico) |
| Preguntas de Kubernetes | Pods, probes, HPA, rollback, CrashLoopBackOff |

---

## 🔴 Escenario 11 — El usuario pulsa "Pagar" dos veces muy rápido

> *"Un usuario hace clic en 'Pagar' dos veces seguidas en 300ms. ¿Qué pasa? ¿Se le cobra dos veces?"*

Este es un escenario **muy típico en entrevistas de banca** porque afecta directamente al dinero del cliente.

---

### 🤔 ¿Qué es una Idempotency Key?

**Concepto clave:** Una operación es **idempotente** si ejecutarla una vez o cien veces produce el mismo resultado.

- `GET /cuenta/123` → siempre devuelve el saldo → idempotente ✅
- `POST /pagos` → cada llamada crea un pago nuevo → NO es idempotente ❌

La **Idempotency Key** es un identificador único que el **cliente genera** (UUID) y envía en cada petición. Si el servidor ya procesó esa key → devuelve el resultado anterior sin volver a ejecutar nada.

```
Cliente genera: idempotency-key: "a1b2c3d4-uuid"
↓
Primera llamada  → procesa el pago → guarda resultado con esa key → 200 OK
Segunda llamada  → key ya existe en Redis → devuelve mismo 200 OK INMEDIATAMENTE
                   SIN tocar la base de datos, SIN cobrar de nuevo ✅
```

---

### ❌ Sin Idempotency Key:

```
Click 1 → POST /pagos → pago de 500€ PROCESADO ✅
Click 2 → POST /pagos → pago de 500€ PROCESADO ✅ ← DOBLE CARGO 💸
```

---

### ✅ Con Idempotency Key + Redis:

**Paso 1: El frontend genera un UUID único por intención de pago**

```javascript
// Se genera UNA SOLA VEZ cuando el usuario llega a la pantalla de pago
const idempotencyKey = crypto.randomUUID(); // "a1b2c3d4-5678-..."

// Ambos clicks envían exactamente el mismo UUID
fetch('/api/pagos', {
  method: 'POST',
  headers: { 'Idempotency-Key': idempotencyKey }
});
```

**Paso 2: El backend usa Redis como filtro ANTES de procesar nada**

```java
@PostMapping("/pagos")
public ResponseEntity<PaymentResponse> createPayment(
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @RequestBody PaymentRequest request) {

    String redisKey = "idempotency:payment:" + idempotencyKey;

    // 1. ¿Ya procesamos esta key? → devolver resultado cacheado
    String cached = redis.opsForValue().get(redisKey);
    if (cached != null) {
        log.info("Duplicate request ignored for key: {}", idempotencyKey);
        return ResponseEntity.ok(objectMapper.readValue(cached, PaymentResponse.class));
    }

    // 2. Procesar el pago (solo llega aquí la PRIMERA vez)
    PaymentResponse response = paymentService.process(request);

    // 3. Guardar en Redis con TTL de 24h (se borra solo al día siguiente)
    redis.opsForValue().set(
        redisKey,
        objectMapper.writeValueAsString(response),
        Duration.ofHours(24)
    );

    return ResponseEntity.ok(response);
}
```

---

### ⚠️ El problema de la condición de carrera (Race Condition)

> *"¿Pero si los dos clicks llegan al mismo tiempo, pueden los dos pasar el check de Redis antes de que ninguno haya guardado?"*

**Sí, exactamente.** Si los dos requests llegan en paralelo, ambos leen Redis, ven que no existe la key, y los dos procesan el pago.

**Solución: `SET NX` (Set if Not eXists) — operación atómica en Redis**

```java
// SET key value EX 86400 NX ← atómico: solo UNO gana, el otro pierde
Boolean isFirstRequest = redis.opsForValue().setIfAbsent(
    redisKey,
    "PROCESSING",        // valor provisional mientras se procesa
    Duration.ofHours(24)
);

if (Boolean.FALSE.equals(isFirstRequest)) {
    // Otro hilo ya ganó la carrera → devolver resultado cacheado
    String cached = redis.opsForValue().get(redisKey);
    return ResponseEntity.ok(objectMapper.readValue(cached, PaymentResponse.class));
}

// Solo UN hilo llega aquí → procesar el pago
PaymentResponse response = paymentService.process(request);

// Sobreescribir "PROCESSING" con el resultado real
redis.opsForValue().set(redisKey, objectMapper.writeValueAsString(response), Duration.ofHours(24));
```

**¿Por qué `SET NX` es atómico?** Redis es single-threaded internamente. Aunque lleguen 1000 requests simultáneos los procesa de uno en uno. `SET NX` dice "escribe SOLO si no existe" — Redis garantiza que solo un cliente ganará la carrera.

---

### 🆚 ¿Idempotency Key vs Lock de BD? ¿Cuándo usar cada uno?

| Situación | Solución recomendada | Por qué |
|---|---|---|
| Usuario pulsa "Pagar" 2 veces (mismo pago) | **Idempotency Key + Redis SET NX** | Más ligero, no bloquea la BD |
| 2 usuarios compran el último artículo | **Optimistic/Pessimistic Lock en BD** | Son dos operaciones distintas, no duplicados |
| Reintento automático de red (mismo HTTP request) | **Idempotency Key** | El proxy/SDK reintenta con la misma key |
| Transferencia multi-servicio | **Idempotency Key en cada servicio + Saga** | Cada paso del saga necesita ser idempotente |

---

### 📌 Resumen para decirle al entrevistador

> *"Para evitar el doble cobro cuando un usuario hace clic dos veces, uso una Idempotency Key generada por el cliente: un UUID único por intención de pago. En el backend, antes de procesar nada, hago un `SET NX` en Redis —que es atómico— con esa key. Si ya existe, devuelvo el resultado cacheado sin tocar la base de datos. Si no existe, soy el único que ganó la carrera, proceso y guardo el resultado con TTL de 24 horas. Esto también cubre los reintentos automáticos de red, que son igual de peligrosos que el doble clic."*

---

## 🔴 Escenario 12 — Preguntas de Kubernetes que te pueden hacer

> *"Aunque no seas el DevOps del equipo, en banca con microservicios te preguntarán por K8s. Aquí tienes todo lo que necesitas saber para no quedarte en blanco."*

---

### 🧱 Conceptos básicos — qué es cada cosa

**¿Qué es Kubernetes (K8s)?**
Es el sistema que **gestiona dónde y cómo se ejecutan tus microservicios** en producción. Tú le dices "quiero 3 copias de mi payment-service corriendo" y K8s se encarga de que siempre haya exactamente 3, aunque una máquina falle.

```
Sin K8s: arrancas el JAR manualmente en un servidor
         → si el servidor cae, el servicio muere hasta que alguien lo note

Con K8s: detecta que el pod cayó en segundos
         → lo reinicia automáticamente en otra máquina → sin downtime ✅
```

**¿Qué es un Pod?**
La unidad mínima de K8s. Básicamente es **tu contenedor Docker ejecutándose**, gestionado por K8s. Tu microservicio Java = un Pod.

**¿Qué es un Deployment?**
La "receta" que le das a K8s: *"quiero 3 pods de payment-service, con esta imagen Docker, con 512MB de RAM"*. K8s crea y gestiona los pods automáticamente.

**¿Qué es un Service (K8s Service)?**
Los pods tienen IPs que cambian constantemente. El Service es un nombre DNS fijo que siempre apunta a los pods disponibles — funciona como balanceador de carga interno.

**¿Qué es un Namespace?**
Separación lógica dentro del cluster. Ejemplo: `banking-prod` y `banking-dev` en el mismo K8s, completamente aislados.

> ⚠️ **Confusión frecuente — Cluster vs Namespace vs Pod:**
>
> ```
> CLUSTER (toda la infraestructura K8s — una sola "instalación")
> │
> ├── Namespace: banking-prod          ← entorno de producción
> │     ├── Pod: payment-service-abc
> │     ├── Pod: payment-service-xyz   ← 3 réplicas del mismo microservicio
> │     ├── Pod: payment-service-def
> │     └── Pod: order-service-111
> │
> └── Namespace: banking-dev           ← entorno de desarrollo (mismo cluster, aislado)
>       ├── Pod: payment-service-aaa
>       └── Pod: order-service-bbb
> ```
>
> - **Cluster** = toda la instalación de K8s (normalmente uno por empresa o por región)
> - **Namespace** = carpeta lógica dentro del cluster para separar entornos o equipos
> - **Pod** = tu microservicio concreto corriendo
>
> Por eso `kubectl get pods -n banking-prod` significa:
> *"muéstrame los pods que están dentro del namespace banking-prod"*
> NO estás cambiando de cluster, solo estás mirando dentro de una "carpeta" concreta.

---

### 🔧 Comandos básicos (entiéndelos, no los memorices)

```bash
# Ver todos los pods en ejecución
kubectl get pods -n banking-prod

# Ver los logs de tu microservicio (como el System.out de producción)
kubectl logs payment-service-abc123 -n banking-prod

# Ver logs en tiempo real
kubectl logs -f payment-service-abc123 -n banking-prod

# Diagnosticar por qué un pod falla (CrashLoopBackOff, OOMKilled, etc.)
kubectl describe pod payment-service-abc123 -n banking-prod

# ROLLBACK URGENTE cuando un deploy rompe producción
kubectl rollout undo deployment/payment-service -n banking-prod

# Ver el estado del rollout
kubectl rollout status deployment/payment-service -n banking-prod

# Escalar manualmente a 5 réplicas (emergencia)
kubectl scale deployment/payment-service --replicas=5 -n banking-prod
```

---

### ❓ Preguntas típicas de K8s en entrevista + respuestas

**"¿Qué es un liveness probe y un readiness probe?"**

```
Liveness probe:  "¿sigues vivo?"
                 Si falla → K8s mata el pod y crea uno nuevo
                 Caso: deadlock, el pod no responde → reinicio automático ✅

Readiness probe: "¿estás listo para recibir tráfico?"
                 Si falla → K8s saca el pod del balanceador pero NO lo mata
                 Caso: pod arrancando, conectándose a BD (tarda 15s)
                 → K8s no le manda requests hasta que esté listo ✅
```

```yaml
livenessProbe:
  httpGet:
    path: /actuator/health/liveness   # Spring Boot Actuator lo expone automáticamente
    port: 8080
  initialDelaySeconds: 30             # Espera 30s (tiempo de arranque del JAR)
  periodSeconds: 10

readinessProbe:
  httpGet:
    path: /actuator/health/readiness
    port: 8080
  initialDelaySeconds: 20
  periodSeconds: 5
```

---

**"¿Qué es un HPA?"**

HPA = Horizontal Pod Autoscaler. K8s monitoriza el CPU y escala automáticamente.

```
Sin HPA: pico de tráfico → mismos pods → se saturan → 500 errors 💥
Con HPA: pico de tráfico → K8s crea más pods en ~60s → sistema aguanta ✅
         tráfico baja   → K8s elimina pods sobrantes → ahorra costes ✅
```

```yaml
spec:
  minReplicas: 3      # Siempre al menos 3 (alta disponibilidad)
  maxReplicas: 20     # Tope para no reventar la BD con conexiones
  metrics:
    - type: Resource
      resource:
        name: cpu
        target:
          averageUtilization: 70   # Si CPU > 70% → escala
```

---

**"¿Qué es un CrashLoopBackOff?"**

```
El pod arranca → falla (exception al inicio, no puede conectar BD, variable faltante...)
→ K8s lo reinicia → vuelve a fallar → K8s espera más → reinicia...
→ en bucle con esperas crecientes: 10s → 20s → 40s → 80s → 300s

Diagnóstico:
  kubectl describe pod <nombre>    → ver el REASON del fallo
  kubectl logs <nombre> --previous → logs del intento ANTERIOR (el que crasheó)

Causas típicas: password de BD incorrecta, variable de entorno que falta,
                OOMKilled (se quedó sin memoria), puerto ya ocupado
```

---

**"¿Qué es un ConfigMap y un Secret?"**

```
ConfigMap: configuración NO sensible
           KAFKA_BOOTSTRAP_SERVERS=kafka:9092, APP_ENV=production

Secret:    configuración SENSIBLE, almacenada cifrada en K8s (o en Vault)
           Contraseñas de BD, API keys, certificados TLS

Tu JAR los lee como variables de entorno → sin hardcodear credenciales en el código ✅
Puedes cambiar config sin recompilar la app ✅
```

---

**"¿Qué diferencia hay entre Deployment y StatefulSet?"**

```
Deployment:   para microservicios SIN estado (tu código Java)
              Los pods son intercambiables: da igual cuál muere
              K8s les pone nombres aleatorios: payment-service-abc123

StatefulSet:  para servicios CON estado (Kafka, Redis, bases de datos)
              Identidad fija: kafka-0, kafka-1, kafka-2
              Si kafka-1 muere → K8s crea otro kafka-1 con los mismos datos
              El orden de arranque importa (primero kafka-0, luego kafka-1...)
```

---

**"¿Qué pasa cuando haces `kubectl rollout undo`?"**

```
K8s guarda el historial de deployments (últimas 10 versiones por defecto)
kubectl rollout undo → activa la versión anterior mediante rolling update al revés:
  1. Crea pods con la imagen anterior
  2. Espera a que pasen el readiness probe ✅
  3. Mata pods con la imagen nueva
  → En ~30 segundos producción vuelve a estable
  → Sin downtime porque siempre hay pods disponibles durante el cambio ✅
```

---

**"¿Cómo configuras los resources de un pod y por qué importa?"**

```yaml
resources:
  requests:           # Lo mínimo reservado: K8s no pondrá el pod en un nodo sin esto
    memory: "256Mi"
    cpu: "250m"       # 250 milicores = 0.25 CPU
  limits:             # El máximo que puede consumir
    memory: "512Mi"   # Si supera → OOMKilled (pod reiniciado por K8s)
    cpu: "500m"
```

> **Importante en banca:** sin `limits`, un pod con memory leak puede comerse toda la RAM del nodo y tumbar los demás pods del servidor. Siempre se ponen.

---

### 📌 Resumen para decirle al entrevistador sobre K8s

> *"En mi día a día con K8s lo que más manejo es el ciclo de vida de los pods: configuro liveness y readiness probes apoyándome en Spring Boot Actuator para que K8s sepa cuándo el servicio está realmente listo para recibir tráfico. Uso HPA para escalar automáticamente en picos de carga y limits de recursos para evitar que un pod con memory leak afecte a los demás. Para configuración sensible uso Secrets de K8s o Vault, nunca hardcodeada en el JAR. Y cuando un deploy rompe producción, el primer paso siempre es `kubectl rollout undo` —30 segundos para volver a estable— mientras se investiga la causa raíz."*
