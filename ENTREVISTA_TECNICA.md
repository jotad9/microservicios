# 🏦 Respuestas — Entrevista Técnica Backend Banca Corporativa
### Java / Spring Boot / Microservicios

---

## 🏗️ Arquitectura y Diseño

---

### 1. ¿Cómo diseñarías un microservicio de pagos desde cero?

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

### 2. ¿Cuándo comunicación síncrona (REST/gRPC) vs. asíncrona (Kafka)?

**Regla de decisión:**

| Criterio | Síncrona (REST/gRPC) | Asíncrona (Kafka) |
|---|---|---|
| ¿Necesitas respuesta inmediata? | ✅ Sí | ❌ No aplica |
| ¿El emisor depende del resultado? | ✅ Sí | ❌ No |
| ¿Alta disponibilidad sin acoplamiento? | ❌ Frágil | ✅ Ideal |
| ¿Múltiples consumidores del mismo evento? | ❌ Ineficiente | ✅ Natural con topics |
| ¿Auditoría y replay de eventos? | ❌ Difícil | ✅ Kafka retiene historial |

**Ejemplo real del proyecto (order-service / inventory-service / notification-service):**

En este workspace, cuando el `order-service` crea un pedido:
- Usa **REST síncrono** para validar stock contra `inventory-service` (necesita respuesta inmediata para confirmar o rechazar el pedido).
- Usa **Kafka asíncrono** (`OrderEventListener`) para notificar al `notification-service` porque no necesita esperar la confirmación del email.

```java
// Síncrono: necesito saber si hay stock AHORA
ResponseEntity<StockResponse> stock = inventoryClient.checkStock(itemId);
if (!stock.getBody().isAvailable()) throw new InsufficientStockException();

// Asíncrono: la notificación puede llegar con slight delay, no es crítico
kafkaTemplate.send("order-events", new OrderCreatedEvent(orderId));
```

---

### 3. Patrones de resiliencia con Spring Boot

> La idea central de todos estos patrones es la misma: **fallar rápido y de forma controlada**, en lugar de fallar lento y de forma caótica. En banca, un servicio caído no puede tumbar todo el sistema.

---

#### Dependencia: Resilience4j

```xml
<dependency>
    <groupId>io.github.resilience4j</groupId>
    <artifactId>resilience4j-spring-boot3</artifactId>
</dependency>
```

---

### 🔌 Patrón 1 — Circuit Breaker (el más importante)

**El problema que resuelve:**

Imagina que tu `payment-service` llama a un banco externo que está caído. Sin Circuit Breaker:

```
Request 1  → espera 30s → timeout ❌
Request 2  → espera 30s → timeout ❌
Request 3  → espera 30s → timeout ❌
...
Request 200 → todos los hilos de Tomcat están bloqueados esperando
            → TU servicio también se cae aunque NO es el que falla
            → Efecto dominó: todo el sistema cae por un servicio externo
```

**Con Circuit Breaker:**

```
Request 1-5  → fallan → Circuit Breaker cuenta los fallos
Request 6    → Circuit Breaker se ABRE
Request 7-N  → respuesta instantánea de fallback (sin llamar al banco externo)
             → tus hilos están libres → tu servicio sigue funcionando
```

**Los 3 estados del Circuit Breaker:**

```
         Demasiados fallos
CLOSED ────────────────────→ OPEN
(normal, deja pasar)         (cortocircuito, fallback inmediato)
    ↑                              │
    │    Prueba exitosa             │ Después de waitDuration
    │                              ▼
    └──────────────────── HALF-OPEN
                          (deja pasar N peticiones de prueba)
                          Si funcionan → vuelve a CLOSED
                          Si fallan    → vuelve a OPEN
```

```java
@Service
public class PaymentGatewayService {

    // Si este método falla, Spring llama automáticamente a fallbackPayment
    @CircuitBreaker(name = "paymentGateway", fallbackMethod = "fallbackPayment")
    public PaymentResponse sendToBank(PaymentRequest request) {
        return externalBankClient.process(request);  // Llamada al banco externo
    }

    // Mismo método pero con Exception como parámetro extra
    // Spring lo llama cuando el circuit está OPEN o cuando falla
    public PaymentResponse fallbackPayment(PaymentRequest request, Exception ex) {
        log.warn("Circuit open or error for payment {}: {}", request.getId(), ex.getMessage());

        // Opciones de fallback:
        // 1. Encolar para procesar después
        pendingPaymentsQueue.add(request);
        return PaymentResponse.queued(request.getId(), "Processing delayed");

        // 2. O devolver un error controlado al cliente
        // throw new ServiceUnavailableException("Payment service temporarily unavailable");
    }
}
```

```yaml
resilience4j:
  circuitbreaker:
    instances:
      paymentGateway:
        slidingWindowSize: 10               # Analiza las últimas 10 llamadas
        failureRateThreshold: 50            # Si el 50% fallan → abre el circuito
        waitDurationInOpenState: 30s        # Espera 30s antes de pasar a HALF-OPEN
        permittedNumberOfCallsInHalfOpenState: 3  # Deja pasar 3 peticiones de prueba
        slowCallRateThreshold: 80           # También abre si el 80% tardan más de...
        slowCallDurationThreshold: 5s       # ...5 segundos (lentitud también es fallo)
```

---

### 🔄 Patrón 2 — Retry (reintentar con inteligencia)

**El problema que resuelve:** Fallos transitorios — la red tuvo un micro-corte de 200ms, la BD estaba bajo carga puntual. Sin Retry, ese fallo temporal llega al usuario. Con Retry, se reintenta automáticamente y el usuario no se entera.

**⚠️ IMPORTANTE: NO todo se debe reintentar.**

```
✅ Reintentar:          ❌ NO reintentar:
  - Timeout de red        - 400 Bad Request (el dato es inválido, reintentarlo da igual)
  - 503 Service Down      - 401 Unauthorized (las credenciales son incorrectas)
  - Conexión rechazada    - InsufficientFundsException (el saldo no va a aparecer solo)
  - BD saturada           - 404 Not Found
```

```java
@Service
public class AccountService {

    @Retry(name = "databaseRetry", fallbackMethod = "fallbackSave")
    public void saveTransaction(Transaction tx) {
        transactionRepository.save(tx);
    }

    public void fallbackSave(Transaction tx, Exception ex) {
        // Tras todos los reintentos fallidos, guardamos en una cola de recuperación
        recoveryQueue.add(tx);
        alertingService.alert("Transaction could not be saved after retries", tx.getId());
    }
}
```

```yaml
resilience4j:
  retry:
    instances:
      databaseRetry:
        maxAttempts: 3                      # Intento original + 2 reintentos
        waitDuration: 500ms                 # Espera entre reintentos
        enableExponentialBackoff: true
        exponentialBackoffMultiplier: 2     # 500ms → 1000ms → 2000ms
        retryExceptions:                    # Solo reintenta estos tipos de error
          - org.springframework.dao.TransientDataAccessException
          - java.net.ConnectException
        ignoreExceptions:                   # NUNCA reintenta estos
          - com.bank.exception.InsufficientFundsException
          - com.bank.exception.InvalidIbanException
```

**Visualización del backoff exponencial:**

```
Intento 1 → falla ❌
   espera 500ms
Intento 2 → falla ❌
   espera 1000ms
Intento 3 → falla ❌
   espera 2000ms
→ Se agota → llama al fallback
```

**¿Por qué exponencial y no fijo?** Si todos los servicios reintentan al mismo tiempo con intervalo fijo, generan un pico de carga simultáneo que puede tumbar el servicio que intenta recuperarse. El backoff exponencial + un pequeño jitter aleatorio dispersa los reintentos en el tiempo.

```yaml
        randomizedWaitFactor: 0.2  # Añade ±20% aleatorio al tiempo de espera
                                   # 500ms se convierte en entre 400ms y 600ms
                                   # Evita que 1000 instancias reintenten exactamente a la vez
```

---

### 🚧 Patrón 3 — Bulkhead (compartimentar el barco)

**El problema que resuelve:** Sin Bulkhead, un servicio lento puede consumir TODOS los hilos disponibles de tu aplicación, dejando sin recursos al resto de operaciones.

**Analogía:** Los barcos tienen compartimentos estancos (bulkheads). Si uno se inunda, los demás no se ven afectados. Tu aplicación debe funcionar igual.

```
SIN Bulkhead:
  Thread pool: 200 hilos en total
  Banco externo lento → acumula 200 llamadas esperando → 200 hilos ocupados
  → Una consulta de saldo (rápida) no puede procesarse → NO HAY HILOS LIBRES
  → Todo el servicio se degrada por culpa de UN servicio externo

CON Bulkhead:
  Banco externo → máximo 10 hilos reservados
  Consulta saldo → máximo 50 hilos reservados
  Notificaciones → máximo 20 hilos reservados
  → Si el banco externo satura sus 10 hilos, el resto sigue funcionando
```

```java
@Service
public class ExternalBankService {

    @Bulkhead(name = "externalBank", fallbackMethod = "fallbackBank")
    public BankResponse callExternalBank(String iban) {
        return externalBankClient.query(iban);
    }

    public BankResponse fallbackBank(String iban, BulkheadFullException ex) {
        // Se llega aquí cuando los 10 slots del bulkhead están ocupados
        // No es un error del banco externo, es que hay demasiadas llamadas simultáneas
        return BankResponse.degraded("Service at capacity, try again shortly");
    }
}
```

```yaml
resilience4j:
  bulkhead:
    instances:
      externalBank:
        maxConcurrentCalls: 10      # Máximo 10 llamadas simultáneas al banco externo
        maxWaitDuration: 100ms      # Si los 10 están ocupados, espera max 100ms
                                    # Si sigue sin haber hueco → BulkheadFullException
```

**Bulkhead de tipo ThreadPool** (más aislamiento, cada servicio tiene su propio pool):

```yaml
resilience4j:
  thread-pool-bulkhead:
    instances:
      externalBank:
        maxThreadPoolSize: 10
        coreThreadPoolSize: 5
        queueCapacity: 20       # Cola de espera antes de rechazar
```

---

### ⏱️ Patrón 4 — Timeout

**El problema que resuelve:** Sin timeout, una llamada puede quedarse esperando indefinidamente, bloqueando el hilo para siempre.

```java
@Service
public class FraudCheckService {

    // TimeLimiter requiere que el método devuelva CompletableFuture
    @TimeLimiter(name = "fraudCheck", fallbackMethod = "fallbackFraud")
    public CompletableFuture<FraudResult> checkFraud(PaymentRequest req) {
        return CompletableFuture.supplyAsync(() -> fraudEngine.evaluate(req));
    }

    public CompletableFuture<FraudResult> fallbackFraud(PaymentRequest req,
                                                         TimeoutException ex) {
        // El motor de fraude tardó más de 2s → decisión conservadora
        log.warn("Fraud check timeout for payment {}, applying conservative rule", req.getId());
        return CompletableFuture.completedFuture(FraudResult.requiresManualReview());
    }
}
```

```yaml
resilience4j:
  timelimiter:
    instances:
      fraudCheck:
        timeoutDuration: 2s         # Si tarda más de 2s → TimeoutException → fallback
        cancelRunningFuture: true   # Cancela el hilo que está ejecutando la operación
```

---

### 🔗 Combinar varios patrones (el uso real en banca)

En producción los patrones se combinan. El orden de aplicación importa:

```java
// Orden recomendado: Bulkhead → CircuitBreaker → Retry → TimeLimiter
@Bulkhead(name = "externalBank")
@CircuitBreaker(name = "externalBank", fallbackMethod = "fallback")
@Retry(name = "externalBank")
@TimeLimiter(name = "externalBank")
public CompletableFuture<BankResponse> callBank(String iban) {
    return CompletableFuture.supplyAsync(() -> bankClient.query(iban));
}
```

**¿Por qué ese orden?**

```
1. Bulkhead primero   → si no hay hueco disponible, rechaza antes de hacer nada
2. CircuitBreaker     → si el circuito está abierto, rechaza sin esperar
3. Retry              → si falla, reintenta N veces
4. TimeLimiter último → si cada intento individual tarda demasiado, lo corta
```

---

### 📊 Monitorización de los patrones (imprescindible en banca)

Resilience4j expone métricas automáticamente a Micrometer → Prometheus → Grafana:

```yaml
management:
  health:
    circuitbreakers:
      enabled: true   # /actuator/health muestra el estado de cada circuit breaker
  metrics:
    distribution:
      percentiles-histogram:
        resilience4j.circuitbreaker.calls: true
```

**Métricas clave a tener en un dashboard:**

```
resilience4j_circuitbreaker_state          → CLOSED/OPEN/HALF_OPEN por instancia
resilience4j_circuitbreaker_failure_rate   → % de fallos (alerta si > 40%)
resilience4j_retry_calls_total             → cuántos reintentos se están produciendo
resilience4j_bulkhead_available_slots      → si llega a 0 → estás al límite
resilience4j_timelimiter_timeout_total     → cuántos timeouts por minuto
```

---

### Resumen visual — cuándo usar cada uno

```
¿El servicio externo está CAÍDO o muy lento?
    → Circuit Breaker: corta el circuito, devuelve fallback inmediato

¿El fallo es PUNTUAL / transitorio (micro-corte de red)?
    → Retry con backoff exponencial

¿Un servicio lento puede CONSUMIR todos tus hilos?
    → Bulkhead: ponle un límite de concurrencia

¿Una operación puede quedarse esperando PARA SIEMPRE?
    → TimeLimiter: ponle un tiempo máximo

En producción: los 4 juntos, en capas.
```

> 💬 **Para el entrevistador:** *"El objetivo de todos estos patrones es el mismo: que un fallo en un servicio externo no se propague en cascada y tumbe todo el sistema. Circuit Breaker para fallos sostenidos, Retry para fallos transitorios, Bulkhead para aislar recursos, y TimeLimiter para garantizar que ninguna operación se queda bloqueada indefinidamente. En banca los combino todos y los monitorizó con métricas en Grafana para detectar degradación antes de que llegue al cliente."*

---

### 4. 5 microservicios que necesitan el estado de una cuenta bancaria — ¿cómo evitar acoplamiento?

**Solución: Event-Driven con Event Sourcing parcial**

```
[account-service] → publica → Kafka topic: "account-events"
                                     ↓
              ┌──────────┬──────────┬──────────┬──────────┐
         [payment]  [loans]  [cards]  [fraud]  [report]
         (cada uno mantiene su propia copia local del estado relevante)
```

**Principios aplicados:**

1. **Single Source of Truth**: `account-service` es el único que escribe el estado de cuenta.
2. **Replica local**: cada servicio guarda solo los campos que necesita en su propia BD (CQRS read model).
3. **Consistencia eventual**: aceptable para saldo visible; para transacciones críticas se usa saga.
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
```

```java
// fraud-service consume y mantiene su réplica
@KafkaListener(topics = "account-events")
public void onAccountBalanceUpdated(AccountBalanceUpdatedEvent event) {
    fraudRiskCache.updateBalance(event.getAccountId(), event.getNewBalance());
}
```

---

### 5. Patrón Saga — transferencia bancaria entre múltiples servicios

**¿Qué es?** Saga es un patrón para gestionar transacciones distribuidas largas divididas en pasos locales, donde cada paso tiene su transacción compensatoria en caso de fallo.

**Dos variantes:**

| | Choreography | Orchestration |
|---|---|---|
| Control | Eventos reactivos entre servicios | Un orquestador central (Saga Manager) |
| Acoplamiento | Bajo | Medio |
| Visibilidad | Difícil de trazar | Clara |
| Recomendado para | Flujos simples (2-3 pasos) | Flujos complejos (banca) |

**Saga de transferencia (Orchestration con Spring State Machine o Temporal):**

```
[transfer-orchestrator]
        ↓ 1. DebitSourceAccount       → [account-service]  ✅ OK
        ↓ 2. ReserveFunds             → [ledger-service]   ✅ OK
        ↓ 3. CreditTargetAccount      → [account-service]  ❌ FALLO
              ↓ COMPENSACIÓN
        ↑ 3. ReleaseReservedFunds     → [ledger-service]   ↩️
        ↑ 4. CreditSourceAccount      → [account-service]  ↩️ (rollback)
```

```java
@SagaOrchestrator
public class TransferSaga {

    @StartSaga
    @SagaEventHandler(associationProperty = "transferId")
    public void on(TransferInitiatedEvent event) {
        DebitCommand debit = new DebitCommand(event.getSourceAccount(), event.getAmount());
        commandGateway.send(debit);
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

---

## ☕ Java & Spring Boot

---

### 6. `@Transactional(propagation = REQUIRES_NEW)` vs `REQUIRED`

| | `REQUIRED` (default) | `REQUIRES_NEW` |
|---|---|---|
| Si hay transacción activa | Se une a ella | La suspende y abre una nueva |
| Commit/Rollback | Comparte el destino de la transacción padre | Independiente |
| Caso de uso | Operaciones que forman parte de la misma unidad de trabajo | Cuando necesitas que algo persista aunque el padre falle |

**Caso de uso concreto en banca — Auditoría de intentos fallidos:**

```java
@Service
public class PaymentService {

    @Transactional  // REQUIRED: si falla, hace rollback de todo, INCLUIDO el log
    public void processPayment(PaymentRequest req) {
        validateFunds(req);          // Puede lanzar InsufficientFundsException
        debitAccount(req);
        auditService.logAttempt(req, "SUCCESS");  // ⚠️ Se deshace si hay rollback posterior
    }
}

@Service
public class AuditService {

    @Transactional(propagation = Propagation.REQUIRES_NEW)  // ✅ Transacción propia
    public void logAttempt(PaymentRequest req, String status) {
        // Este INSERT persiste AUNQUE el pago falle y haga rollback
        auditRepo.save(new AuditLog(req.getId(), status, Instant.now()));
    }
}
```

> En banca, la auditoría **siempre debe persistir** aunque la operación de negocio falle. Si usaras `REQUIRED`, el log de auditoría también haría rollback y perderías la trazabilidad regulatoria. Con `REQUIRES_NEW` garantizas que el registro de auditoría es atómico e independiente.

---

### 7. Gestión de configuración sensible en Spring Boot distribuido

**Estrategia en capas:**

```
Desarrollo local   → application.properties (sin secretos reales)
CI/CD pipeline     → Variables de entorno inyectadas por el pipeline (GitHub Actions secrets)
Pre-prod / Prod    → HashiCorp Vault + Spring Cloud Config
```

**Spring Cloud Config + Vault:**

```yaml
# bootstrap.yml
spring:
  cloud:
    vault:
      uri: https://vault.internal.bank.com
      authentication: KUBERNETES     # En K8s usa el ServiceAccount token
      kv:
        enabled: true
        backend: secret
        default-context: payment-service
  config:
    import: vault://
```

```java
// Las propiedades de Vault se inyectan igual que cualquier @Value
@Value("${db.password}")
private String dbPassword;

@Value("${kafka.ssl.keystore-password}")
private String kafkaKeystorePassword;
```

**Buenas prácticas adicionales:**
- **Rotación automática de secretos**: Vault + Spring Cloud Vault renuevan el token dinámico sin reiniciar la app.
- **Nunca en repositorio Git**: `.gitignore` + pre-commit hooks que detectan credenciales (`detect-secrets`, `git-secrets`).
- **Secrets en K8s**: `ExternalSecrets Operator` sincroniza Vault → Kubernetes Secrets.
- **Cifrado en tránsito**: Spring Cloud Config Server con cifrado simétrico/asimétrico (`{cipher}...`).

---

### 8. Spring WebFlux vs Spring MVC — modelo de hilos

**Spring MVC (Servlet / Bloqueante):**
```
Request → Thread del pool (Tomcat, ~200 threads)
           → Hilo bloqueado mientras espera BD / API externa
           → Libera el hilo al responder
```
- Pool típico: 200 hilos → máximo 200 requests concurrentes en espera.
- Bueno cuando: lógica síncrona, equipos acostumbrados al modelo imperativo.

**Spring WebFlux (Reactor / No bloqueante):**
```
Request → Event Loop (Netty, pocos hilos = nº CPUs)
           → Suscribe a operaciones asíncronas (no bloquea el hilo)
           → El mismo hilo atiende otros requests mientras espera
```
- Unos pocos hilos pueden atender miles de requests concurrentes.
- Bueno cuando: muchas llamadas I/O (APIs externas, Kafka, BD reactiva).

**¿Cuándo elegiría WebFlux en banca de baja latencia?**

```java
// Servicio de consulta de posición global: agrega datos de 5 servicios externos
@GetMapping("/v1/accounts/{id}/position")
public Mono<GlobalPosition> getPosition(@PathVariable String id) {
    return Mono.zip(
        accountClient.getBalance(id),          // llamada reactiva
        loansClient.getPendingLoans(id),        // en paralelo
        cardsClient.getActiveCards(id),         // en paralelo
        depositsClient.getDeposits(id),         // en paralelo
        investmentClient.getPortfolio(id)       // en paralelo
    ).map(tuple -> GlobalPosition.from(tuple)); // Se ensambla cuando llegan todas
}
// Tiempo total ≈ max(latencia individual), no suma de todas
```

> Elegiría **WebFlux** en servicios de consulta con muchas llamadas I/O paralelas (posición global, dashboards). Elegiría **MVC** en servicios con lógica de negocio compleja, transacciones JPA y equipos sin experiencia reactiva — la complejidad de depurar Reactor en producción es real.

---

### 9. Versionado de APIs REST con consumidores en producción

**Estrategia de versionado:**

```
Opción A: URI path    → /v1/payments  /v2/payments     ✅ Más clara, recomendada
Opción B: Header      → Accept: application/vnd.bank.v2+json
Opción C: Query param → /payments?version=2             ❌ No semántica REST
```

**Proceso para un breaking change:**

```
1. Publicar /v2 en paralelo con /v1 (never delete v1 immediately)
2. Notificar a todos los consumidores con deprecation notice (header Sunset)
3. Período de convivencia (mínimo 3-6 meses en banca)
4. Monitorizar tráfico en /v1 hasta que llegue a 0
5. Retirar /v1 con comunicación formal
```

```java
@RestController
@RequestMapping("/v1/payments")
@Deprecated  // Marcado como deprecated para documentación
public class PaymentControllerV1 { ... }

@RestController
@RequestMapping("/v2/payments")
public class PaymentControllerV2 { ... }
```

```java
// Añadir header Sunset en /v1 para informar a consumidores
@GetMapping
public ResponseEntity<List<PaymentV1Dto>> getPayments() {
    return ResponseEntity.ok()
        .header("Sunset", "Sat, 31 Dec 2026 23:59:59 GMT")
        .header("Deprecation", "true")
        .header("Link", "</v2/payments>; rel=\"successor-version\"")
        .body(paymentService.findAllV1());
}
```

**Estrategia de compatibilidad hacia atrás:**
- Nunca eliminar campos del response (solo añadir nuevos).
- Nunca hacer obligatorio un campo que antes era opcional.
- Usar `@JsonIgnoreProperties(ignoreUnknown = true)` en clientes.

---

### 10. Evitar N+1 queries en JPA con Oracle/PostgreSQL bajo alta carga

**El problema N+1:**
```java
// ❌ MAL: 1 query para las cuentas + N queries para cada titular
List<Account> accounts = accountRepo.findAll();
accounts.forEach(a -> System.out.println(a.getHolder().getName())); // N queries extra
```

**Soluciones:**

**1. FETCH JOIN en JPQL:**
```java
@Query("SELECT a FROM Account a JOIN FETCH a.holder WHERE a.status = :status")
List<Account> findActiveWithHolder(@Param("status") AccountStatus status);
```

**2. EntityGraph para casos puntuales:**
```java
@EntityGraph(attributePaths = {"holder", "transactions"})
List<Account> findByBranch(String branchCode);
```

**3. Batch Size para colecciones lazy:**
```java
@OneToMany(mappedBy = "account", fetch = FetchType.LAZY)
@BatchSize(size = 50)  // Carga 50 transacciones en un solo IN() en lugar de N queries
private List<Transaction> transactions;
```

**4. Proyecciones para lecturas (evitar cargar entidades completas):**
```java
public interface AccountSummary {
    String getIban();
    BigDecimal getBalance();
    String getHolderName();
}

List<AccountSummary> findProjectedByBranchCode(String branchCode);
// Spring Data genera un SELECT solo de esos campos, sin cargar la entidad completa
```

**5. QueryDSL / JOOQ para queries complejas de reporting:**
```java
// JOOQ genera SQL nativo optimizado para Oracle, con hints si hace falta
List<AccountSummaryRecord> result = dsl
    .select(ACCOUNT.IBAN, ACCOUNT.BALANCE, HOLDER.NAME)
    .from(ACCOUNT)
    .join(HOLDER).on(ACCOUNT.HOLDER_ID.eq(HOLDER.ID))
    .where(ACCOUNT.STATUS.eq("ACTIVE"))
    .orderBy(ACCOUNT.BALANCE.desc())
    .fetch();
```

**Detección en CI:** Habilitar `spring.jpa.show-sql=true` + plugin `datasource-proxy` para contar queries por request en tests de integración.

---

## 📨 Mensajería y Kafka

---

### 11. Exactly-Once Semantics en Kafka para transacciones financieras

**Los tres niveles de garantía:**

| Garantía | Riesgo | Configuración |
|---|---|---|
| At-most-once | Pérdida de mensajes | `acks=0` |
| At-least-once | Mensajes duplicados | `acks=all` + reintentos |
| **Exactly-once** | **Sin pérdida ni duplicados** | **Transacciones Kafka + idempotencia** |

**Configuración del Producer:**
```java
@Bean
public ProducerFactory<String, Object> producerFactory() {
    Map<String, Object> props = new HashMap<>();
    props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);       // Evita duplicados por reintento
    props.put(ProducerConfig.ACKS_CONFIG, "all");                    // Todos los replicas confirman
    props.put(ProducerConfig.TRANSACTIONAL_ID_CONFIG, "payment-tx-1"); // ID único por instancia
    props.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
    return new DefaultKafkaProducerFactory<>(props);
}
```

**Transacción Kafka (read-process-write atómico):**
```java
@Transactional("kafkaTransactionManager")
public void processAndPublish(PaymentCommand command) {
    // 1. Leer de Kafka (o recibir el evento)
    // 2. Procesar lógica de negocio
    Payment payment = paymentService.process(command);
    
    // 3. Publicar resultado — todo o nada
    kafkaTemplate.send("payment-results", payment.getId().toString(),
        new PaymentProcessedEvent(payment));
}
```

**Idempotencia adicional en el consumidor:**
```java
@KafkaListener(topics = "payment-commands")
public void consume(PaymentCommand command) {
    // Guard de idempotencia: si ya procesé este paymentId, ignoro
    if (processedPaymentsCache.contains(command.getPaymentId())) {
        log.warn("Duplicate message ignored: {}", command.getPaymentId());
        return;
    }
    processAndPublish(command);
    processedPaymentsCache.add(command.getPaymentId());
}
```

---

## 🔁 DEEP DIVE — Idempotencia: cómo evitar que el usuario compre dos veces

> Esta sección amplía la pregunta 11. Es un tema transversal que puede salir en cualquier punto de la entrevista.

---

### El problema real — ¿por qué ocurre?

Imagina este escenario:

```
Usuario pulsa "Comprar"
    → Frontend envía POST /v1/orders
        → Red lenta... timeout en el cliente (el servidor SÍ procesó el pedido)
    → Frontend muestra error "no se pudo conectar"
    → Usuario pulsa "Comprar" otra vez (o el frontend reintenta automáticamente)
        → Se crea un SEGUNDO pedido idéntico 💸💸
```

Esto puede pasar por:
- **Doble clic del usuario** (el clásico).
- **Timeout en el cliente** pero el servidor ya procesó la petición.
- **Retry automático** del navegador, del API Gateway, o de Feign/RestTemplate.
- **Kafka redelivery**: un consumidor procesó el mensaje, pero falló *antes* de hacer el commit del offset → Kafka reenvía el mismo mensaje.

---

### La solución: Idempotency Key

**Principio:** Una operación idempotente ejecutada N veces produce el mismo resultado que ejecutada 1 vez.

```
F(x) = F(F(x)) = F(F(F(x))) ...   ← idempotente
```

**La clave:** el **cliente genera un ID único** (`Idempotency-Key`) para cada intento de operación. El servidor lo usa para detectar si ya procesó esa operación.

```
1er intento:  POST /v1/orders  Idempotency-Key: "abc-123"  → procesa → guarda "abc-123" → 201 Created
2do intento:  POST /v1/orders  Idempotency-Key: "abc-123"  → detecta "abc-123" ya existe → devuelve la respuesta anterior → 201 Created (sin procesar nada nuevo)
```

---

### Implementación completa — Capa HTTP (Spring Boot)

**1. El cliente genera la key (frontend o microservicio llamante):**

```javascript
// Frontend JavaScript
async function comprar(carritoId) {
    // UUID v4 generado UNA SOLA VEZ por intento de compra
    // Se guarda en localStorage para poder reenviar si hay timeout
    const idempotencyKey = localStorage.getItem(`idem_${carritoId}`) 
                        || crypto.randomUUID();
    localStorage.setItem(`idem_${carritoId}`, idempotencyKey);

    const response = await fetch('/v1/orders', {
        method: 'POST',
        headers: {
            'Idempotency-Key': idempotencyKey,
            'Content-Type': 'application/json'
        },
        body: JSON.stringify({ carritoId })
    });

    if (response.ok) {
        localStorage.removeItem(`idem_${carritoId}`); // Limpia la key al éxito
    }
}
```

**2. El servidor intercepta y verifica la key:**

```java
// Filtro que intercepta TODAS las peticiones POST/PATCH antes del controller
@Component
@Order(1)
public class IdempotencyFilter extends OncePerRequestFilter {

    private final IdempotencyStore store;     // Redis
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {

        // Solo aplica a métodos que mutan estado
        if (!isMutatingMethod(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String idempotencyKey = request.getHeader("Idempotency-Key");

        // Si no viene key, dejamos pasar (o podemos forzarla según la política)
        if (idempotencyKey == null) {
            chain.doFilter(request, response);
            return;
        }

        // ¿Ya existe una respuesta guardada para esta key?
        Optional<CachedResponse> cached = store.get(idempotencyKey);
        if (cached.isPresent()) {
            // Devolvemos exactamente la misma respuesta que la primera vez
            writeCachedResponse(response, cached.get());
            return;   // ← NO seguimos con el filtro, NO llegamos al controller
        }

        // Primera vez: procesamos y guardamos la respuesta
        ContentCachingResponseWrapper wrappedResponse = 
            new ContentCachingResponseWrapper(response);
        
        chain.doFilter(request, wrappedResponse);  // Ejecuta el controller
        
        // Guardamos la respuesta en Redis con TTL de 24 horas
        store.save(idempotencyKey, CachedResponse.from(wrappedResponse), Duration.ofHours(24));
        wrappedResponse.copyBodyToResponse();
    }
}
```

**3. El store en Redis:**

```java
@Component
public class IdempotencyStore {

    private final RedisTemplate<String, CachedResponse> redis;
    private static final String PREFIX = "idem:";

    public Optional<CachedResponse> get(String key) {
        CachedResponse cached = redis.opsForValue().get(PREFIX + key);
        return Optional.ofNullable(cached);
    }

    public void save(String key, CachedResponse response, Duration ttl) {
        // SET idem:abc-123 <response> EX 86400  (atomic en Redis)
        redis.opsForValue().set(PREFIX + key, response, ttl);
    }
}

@Data
@AllArgsConstructor
public class CachedResponse implements Serializable {
    private int statusCode;
    private String body;
    private Map<String, String> headers;

    public static CachedResponse from(ContentCachingResponseWrapper res) throws IOException {
        return new CachedResponse(
            res.getStatus(),
            new String(res.getContentAsByteArray(), StandardCharsets.UTF_8),
            Map.of("Content-Type", res.getContentType())
        );
    }
}
```

---

### El problema de la concurrencia — Race Condition

**Escenario:** El usuario hace doble clic MUY rápido. Dos peticiones llegan al servidor casi al mismo tiempo, ambas con la misma key. Ambas pasan la comprobación `get()` porque Redis aún no tiene la key guardada → se crean DOS pedidos.

```
Thread A: get("abc-123") → null  ← aún no hay nada
Thread B: get("abc-123") → null  ← tampoco ve nada todavía
Thread A: procesa pedido → guarda "abc-123"
Thread B: procesa pedido → guarda "abc-123" (sobreescribe)
                         ← ¡DOS pedidos creados! 💥
```

**Solución: SET NX (Set if Not eXists) — operación atómica de Redis:**

```java
public boolean tryAcquire(String idempotencyKey) {
    // SET idem:abc-123 "PROCESSING" NX EX 30
    // NX = solo guarda si NO existe → operación atómica
    // EX 30 = expira en 30s por si el proceso muere a mitad
    Boolean acquired = redis.opsForValue()
        .setIfAbsent(PREFIX + idempotencyKey, "PROCESSING", Duration.ofSeconds(30));
    
    return Boolean.TRUE.equals(acquired);
}
```

```java
// En el filtro:
if (!store.tryAcquire(idempotencyKey)) {
    // Otro hilo ya está procesando esta misma key
    response.setStatus(HttpStatus.CONFLICT.value());
    response.getWriter().write("{\"error\": \"Request already being processed\"}");
    return;
}
```

**El flujo completo con race condition resuelto:**

```
Thread A: SET NX "abc-123" → OK (adquirió el lock)
Thread B: SET NX "abc-123" → FAIL → devuelve 409 Conflict al cliente
Thread A: procesa pedido → actualiza "abc-123" con la respuesta final
```

---

### Idempotencia en Kafka — evitar reprocesamiento de mensajes

El problema aquí es diferente: Kafka puede reenviar el mismo mensaje si el consumidor procesa pero falla *antes* de hacer commit del offset.

```
Consumidor recibe mensaje "pay_123"
    → Procesa el pago ✅
    → Actualiza BD ✅
    → Falla ANTES de commitear offset a Kafka ❌
Kafka reenvía "pay_123"
    → Se procesaría el pago por segunda vez 💸
```

**Solución 1 — Guard en base de datos (más robusto):**

```java
@KafkaListener(topics = "payment-commands")
@Transactional  // ← Transacción de BD
public void consume(PaymentCommand command) {
    String paymentId = command.getPaymentId();

    // Intentamos insertar el ID en una tabla de "ya procesados"
    // Si hay duplicado (UK constraint), lanzará excepción → ignoramos
    try {
        processedEventsRepo.insert(new ProcessedEvent(paymentId, Instant.now()));
    } catch (DataIntegrityViolationException e) {
        log.warn("Duplicate Kafka message ignored: {}", paymentId);
        return;  // Ya procesado, salimos sin hacer nada
    }

    // Si llegamos aquí, es la primera vez → procesamos
    paymentService.process(command);
}
```

```sql
CREATE TABLE processed_kafka_events (
    event_id    VARCHAR(36) PRIMARY KEY,   -- UK garantiza atomicidad
    topic       VARCHAR(100),
    processed_at TIMESTAMP,
    INDEX idx_processed_at (processed_at)  -- Para el job de limpieza
);
-- Limpiar registros de más de 7 días (los mensajes Kafka no se reenvían después de eso)
```

**Solución 2 — Outbox Pattern (la más robusta en banca):**

```
En lugar de escribir en BD Y publicar en Kafka por separado (dos operaciones no atómicas),
escribimos todo en la misma transacción de BD:

@Transactional
public void processPayment(PaymentCommand cmd) {
    Payment payment = paymentService.process(cmd);        // 1. Lógica de negocio
    outboxRepo.save(new OutboxEvent("PaymentProcessed",   // 2. Evento pendiente de publicar
                    payment));
    // ← Un solo COMMIT de BD
}

// Un proceso separado (Debezium/scheduler) lee la tabla outbox y publica en Kafka
// Si falla la publicación, reintenta. Si se publica dos veces, el consumidor usa la
// guard de idempotencia de arriba.
```

```
┌─────────────────────────────────────────────────────┐
│                  BD (Oracle)                         │
│  PAYMENTS table         OUTBOX table                 │
│  ┌──────────────┐       ┌──────────────────────┐    │
│  │ pay_123 ✅   │       │ pay_123 | PENDING    │    │──→ Debezium → Kafka
│  └──────────────┘       └──────────────────────┘    │
│         Todo en un solo COMMIT atómico               │
└─────────────────────────────────────────────────────┘
```

---

### Resumen visual del flujo completo

```
USUARIO HACE DOBLE CLIC
        │
        ├── Petición 1 (Idempotency-Key: "abc-123")
        │       │
        │       ▼
        │   Redis SET NX "abc-123" → ✅ OK (primer lock)
        │       │
        │       ▼
        │   Controller → crea Order → persiste BD
        │       │
        │       ▼
        │   Outbox table ← mismo commit
        │       │
        │       ▼
        │   Redis: guarda respuesta final para "abc-123"
        │       │
        │       ▼
        │   Devuelve 201 Created { orderId: "ord_999" }
        │
        └── Petición 2 (Idempotency-Key: "abc-123") — llega milisegundos después
                │
                ▼
            Redis GET "abc-123" → ✅ existe respuesta cacheada
                │
                ▼
            Devuelve 201 Created { orderId: "ord_999" } ← MISMA respuesta, SIN crear nada nuevo
```

---

### ¿Qué decirle al entrevistador? — Guión de respuesta

> 💬 **Respuesta estructurada para la entrevista (método STAR adaptado a técnico):**

---

**"La idempotencia es la garantía de que ejecutar la misma operación múltiples veces produce el mismo resultado que ejecutarla una sola vez. En un sistema bancario es crítica porque los reintentos son inevitables: timeouts de red, doble clic del usuario, retries automáticos del API Gateway..."**

**"Mi implementación tiene tres capas:"**

**1️⃣ Capa HTTP:** *"El cliente genera un UUID v4 como `Idempotency-Key` y lo manda en la cabecera. El servidor tiene un filtro que, antes de llegar al controller, consulta Redis. Si la key ya existe, devuelve la respuesta cacheada sin ejecutar nada. Para evitar la race condition del doble clic simultáneo, uso `SET NX` en Redis, que es atómica."*

**2️⃣ Capa Kafka:** *"Los consumidores Kafka pueden recibir el mismo mensaje dos veces por un rebalance o un fallo antes del commit del offset. Mi guard de idempotencia es una tabla `processed_kafka_events` en BD con el event ID como Primary Key. Intentar insertar un duplicado lanza una excepción de constraint que capturo y descarto silenciosamente. Uso BD en lugar de solo Redis porque la BD es transaccional con el propio procesamiento del pago."*

**3️⃣ Capa de dominio — Outbox Pattern:** *"La operación más robusta es el Outbox Pattern: escribo el pago y el evento pendiente de publicar en la misma transacción de BD. Así nunca tengo un pago procesado sin su evento, ni un evento publicado sin pago. Debezium lee la tabla outbox y publica en Kafka. Si se publica dos veces, la guard del consumidor lo descarta."*

**"Los tres niveles juntos garantizan que incluso en el peor escenario —red inestable, pod reiniciado a mitad del proceso, usuario nervioso haciendo clic— el cliente nunca paga dos veces."**

---

> ⭐ **Punto extra para el entrevistador:** menciona que la `Idempotency-Key` también sirve para **trazabilidad y auditoría**: puedes correlacionar todos los reintentos de una misma operación con un único ID, lo cual en banca es un requisito regulatorio.

---

---

## 🔍 ACLARACIONES IMPORTANTES sobre Idempotencia

---

### ¿Cómo funciona Debezium REALMENTE? ¿Qué hay que instalar?

Tienes razón: en el código solo se ve que guardas en dos tablas. **Debezium es infraestructura externa, no código Java.** Aquí está el cuadro completo:

#### Lo que necesitas instalar / levantar

```
Tu microservicio Spring Boot   ← solo código Java, no sabe nada de Debezium
        │
        │ INSERT en tabla OUTBOX (dentro de tu @Transactional normal)
        ▼
┌──────────────────┐
│  Base de datos   │  ← PostgreSQL / Oracle
│  tabla PAYMENTS  │
│  tabla OUTBOX    │  ← Debezium vigila esta tabla leyendo el WAL/redo log
└──────────────────┘
        │
        │ Debezium lee el transaction log de la BD (no hace SELECT, lee el log interno)
        ▼
┌──────────────────────────────────────────────────────┐
│  Debezium Connector                                   │
│  (proceso Java que corre como Kafka Connect plugin)   │
│  → Lee cambios en OUTBOX                              │
│  → Los transforma en mensajes Kafka                   │
│  → Los publica automáticamente                        │
└──────────────────────────────────────────────────────┘
        │
        ▼
    Kafka topic: "bank.payments.v1"
```

#### ¿Cómo se configura Debezium? — Es solo un JSON, no código Java

```json
// POST http://kafka-connect:8083/connectors
// (lo mandas UNA VEZ para registrar el conector, luego corre solo)
{
  "name": "outbox-connector",
  "config": {
    "connector.class": "io.debezium.connector.postgresql.PostgresConnector",
    "database.hostname": "postgres",
    "database.port": "5432",
    "database.user": "debezium_user",
    "database.password": "secret",
    "database.dbname": "payments_db",
    "table.include.list": "public.outbox_events",   // Solo vigila esta tabla
    "transforms": "outbox",
    "transforms.outbox.type": "io.debezium.transforms.outbox.EventRouter",
    "transforms.outbox.table.field.event.routing.key": "aggregate_id",
    "transforms.outbox.route.topic.replacement": "bank.${routedByValue}.v1"
  }
}
```

#### ¿Qué necesitas tener corriendo en tu servidor/Docker?

```yaml
# docker-compose.yml — lo que necesitas además de tu app
services:

  postgres:
    image: postgres:15
    environment:
      POSTGRES_DB: payments_db
    command: postgres -c wal_level=logical   # ← IMPRESCINDIBLE: activa el WAL lógico

  zookeeper:
    image: confluentinc/cp-zookeeper:7.5.0

  kafka:
    image: confluentinc/cp-kafka:7.5.0

  kafka-connect:                             # ← Aquí vive Debezium
    image: debezium/connect:2.5
    environment:
      BOOTSTRAP_SERVERS: kafka:9092
      GROUP_ID: debezium-group
      CONFIG_STORAGE_TOPIC: debezium-configs
      OFFSET_STORAGE_TOPIC: debezium-offsets
    # Una vez levantado, registras el conector con el JSON de arriba

  your-payment-service:
    build: .
    # Tu app NO sabe que Debezium existe. Solo escribe en la BD.
```

#### ¿Qué pone tu app en la tabla OUTBOX exactamente?

```java
// Entidad de la tabla outbox — es genérica, sirve para cualquier evento
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id
    private UUID id = UUID.randomUUID();

    private String aggregateType;   // "PAYMENT"
    private String aggregateId;     // "pay_123"  ← Debezium usa esto como Kafka key
    private String type;            // "PaymentProcessed"
    private String payload;         // JSON del evento completo
    private Instant createdAt = Instant.now();
}
```

```java
// En tu servicio — esto es TODO lo que hace tu app
@Transactional
public void processPayment(PaymentCommand cmd) {
    Payment payment = new Payment(cmd);
    paymentRepo.save(payment);

    // Construyes el evento como JSON y lo metes en outbox
    String payloadJson = objectMapper.writeValueAsString(
        new PaymentProcessedEvent(payment.getId(), payment.getAmount())
    );

    outboxRepo.save(OutboxEvent.builder()
        .aggregateType("PAYMENT")
        .aggregateId(payment.getId().toString())
        .type("PaymentProcessed")
        .payload(payloadJson)
        .build()
    );
    // COMMIT → Debezium detecta el INSERT y publica en Kafka automáticamente
    // Tu app no hace kafkaTemplate.send() → Debezium lo hace por ti
}
```

#### Resumen mental

```
TU CÓDIGO:    guarda en BD (dos tablas, un commit)
DEBEZIUM:     detecta el insert en outbox → publica en Kafka (automático, sin tu código)
TU CONSUMER:  recibe el mensaje de Kafka como siempre
```

> **En una entrevista** puedes decir: *"Debezium es un Kafka Connector que implementa CDC. Lee el transaction log de PostgreSQL/Oracle (WAL/redo log) y publica los cambios en Kafka. Mi aplicación solo escribe en la tabla outbox dentro de su transacción normal. Debezium y mi app son completamente independientes — si Debezium cae, los eventos quedan en la tabla outbox y se publican cuando vuelve."*

---

### ¿Cómo funciona el filtro Redis realmente? ¿Hace falta instalar algo aparte?

#### Sí, necesitas Redis instalado — pero es MUY sencillo

```yaml
# docker-compose.yml — añades esto
services:
  redis:
    image: redis:7-alpine
    ports:
      - "6379:6379"
    # Eso es todo. Redis arranca sin configuración.
```

```xml
<!-- pom.xml de TU microservicio — solo añades esta dependencia -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
```

```yaml
# application.yml de TU microservicio
spring:
  data:
    redis:
      host: localhost   # o el nombre del servicio en Docker/K8s
      port: 6379
```

**Con eso ya tienes Redis disponible dentro de tu microservicio Spring Boot.** No hay proceso extra de Java, solo el servidor Redis externo (como tienes PostgreSQL externo).

#### ¿Cómo se crea la caché en Redis? — Flujo paso a paso

```
PRIMERA PETICIÓN (Idempotency-Key: "abc-123"):

1. Llega al filtro (antes del controller)
2. Filtro pregunta a Redis: ¿existe "idem:abc-123"?
   → Redis dice: NO
3. Filtro hace SET NX "idem:abc-123" = "PROCESSING"   ← lock atómico
4. La petición llega al controller → se procesa → genera respuesta HTTP
5. El filtro intercepta la respuesta ANTES de enviarla al cliente
6. Guarda en Redis: "idem:abc-123" = { statusCode: 201, body: "{orderId: 'ord_999'}" }
7. Envía la respuesta al cliente
```

```
SEGUNDA PETICIÓN (misma Idempotency-Key: "abc-123"):

1. Llega al filtro
2. Filtro pregunta a Redis: ¿existe "idem:abc-123"?
   → Redis dice: SÍ, aquí está la respuesta: { statusCode: 201, body: "..." }
3. El filtro devuelve esa respuesta directamente
4. El controller NUNCA se ejecuta → no hay segundo pedido
```

#### El código completo y real — todo dentro de tu microservicio

```java
// 1. CONFIGURACIÓN DE REDIS — un @Bean en tu microservicio
@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, CachedResponse> redisTemplate(RedisConnectionFactory factory) {
        RedisTemplate<String, CachedResponse> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);
        // Serialización JSON para que sea legible en Redis
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new Jackson2JsonRedisSerializer<>(CachedResponse.class));
        return template;
    }
}
```

```java
// 2. EL FILTRO — intercepta la respuesta HTTP y la guarda en Redis
@Component
@Order(1)  // Se ejecuta antes que cualquier otra cosa
public class IdempotencyFilter extends OncePerRequestFilter {

    @Autowired
    private RedisTemplate<String, CachedResponse> redis;

    @Override
    protected void doFilterInternal(HttpServletRequest req,
                                    HttpServletResponse res,
                                    FilterChain chain) throws IOException, ServletException {

        String key = req.getHeader("Idempotency-Key");

        // Si no viene la key, pasa sin filtrar
        if (key == null || req.getMethod().equals("GET")) {
            chain.doFilter(req, res);
            return;
        }

        // ¿Ya tenemos respuesta cacheada para esta key?
        CachedResponse cached = redis.opsForValue().get("idem:" + key);
        if (cached != null) {
            // Reescribimos la respuesta con lo que teníamos guardado
            res.setStatus(cached.getStatusCode());
            res.setContentType("application/json");
            res.getWriter().write(cached.getBody());
            return;  // ← El controller no se ejecuta
        }

        // Primera vez: hacemos SET NX para evitar race condition
        Boolean lockAcquired = redis.opsForValue()
            .setIfAbsent("idem:" + key, new CachedResponse(0, "PROCESSING", null),
                         Duration.ofSeconds(30));

        if (!Boolean.TRUE.equals(lockAcquired)) {
            res.setStatus(409);
            res.getWriter().write("{\"error\":\"Already processing\"}");
            return;
        }

        // Envolvemos la respuesta para poder leerla ANTES de enviarla al cliente
        ContentCachingResponseWrapper wrappedRes = new ContentCachingResponseWrapper(res);

        chain.doFilter(req, wrappedRes);  // ← Aquí se ejecuta el Controller

        // Capturamos lo que generó el Controller
        String responseBody = new String(wrappedRes.getContentAsByteArray(), StandardCharsets.UTF_8);
        int statusCode = wrappedRes.getStatus();

        // Guardamos en Redis con TTL de 24 horas
        redis.opsForValue().set(
            "idem:" + key,
            new CachedResponse(statusCode, responseBody, null),
            Duration.ofHours(24)
        );

        // Finalmente enviamos la respuesta al cliente
        wrappedRes.copyBodyToResponse();
    }
}
```

```java
// 3. EL DTO que se guarda en Redis
@Data
@AllArgsConstructor
@NoArgsConstructor
public class CachedResponse implements Serializable {
    private int statusCode;
    private String body;      // El JSON de respuesta tal cual
    private String contentType;
}
```

#### ¿Qué queda en Redis si lo miras con Redis CLI?

```bash
# Conectarte a Redis y ver qué hay guardado
redis-cli

127.0.0.1:6379> KEYS idem:*
1) "idem:abc-123"
2) "idem:xyz-789"

127.0.0.1:6379> GET idem:abc-123
"{\"statusCode\":201,\"body\":\"{\\\"orderId\\\":\\\"ord_999\\\"}\",\"contentType\":\"application/json\"}"

127.0.0.1:6379> TTL idem:abc-123
86342   ← segundos restantes (24 horas desde que se creó)
```

#### Resumen de infraestructura — ¿qué necesito en total?

```
┌─────────────────────────────────────────────────────────────────┐
│  UN SOLO MICROSERVICIO SPRING BOOT                               │
│                                                                  │
│  ┌─────────────────────────────────────────────────────────┐    │
│  │  IdempotencyFilter.java   (intercepta antes del ctrl)   │    │
│  │  PaymentController.java   (lógica de negocio)           │    │
│  │  PaymentService.java                                    │    │
│  │  RedisConfig.java         (configura RedisTemplate)     │    │
│  └─────────────────────────────────────────────────────────┘    │
└─────────────────────────────────────────────────────────────────┘
         │                          │
         ▼                          ▼
   ┌──────────┐              ┌──────────────┐
   │  Redis   │              │  PostgreSQL  │
   │ (cache   │              │  (datos      │
   │  idem)   │              │   reales)    │
   └──────────┘              └──────────────┘

SERVIDORES EXTERNOS: Redis + tu BD
CÓDIGO JAVA EXTRA:   0 líneas fuera de tu microservicio
DEPENDENCIAS EXTRA:  spring-boot-starter-data-redis (1 línea en pom.xml)
```

> **En la entrevista:** *"Redis corre como un proceso separado (como PostgreSQL), pero todo el código que interactúa con él vive dentro de mi microservicio Spring Boot. Añado `spring-boot-starter-data-redis` al pom, configuro `spring.data.redis.host`, y ya tengo `RedisTemplate` disponible como cualquier otro bean. El filtro de idempotencia es un `OncePerRequestFilter` estándar de Spring que se registra automáticamente al ser un `@Component`."*

---

---

### ¿Qué es Debezium? (y por qué aparece con el Outbox Pattern)

**Debezium es una herramienta de Change Data Capture (CDC).**

CDC significa literalmente "captura de cambios en los datos". La idea es simple:

```
Cada vez que algo cambia en tu base de datos (INSERT, UPDATE, DELETE),
Debezium lo detecta y lo publica automáticamente en Kafka.
```

**¿Cómo lo hace?** Leyendo el **transaction log** de la base de datos (el WAL en PostgreSQL, el redo log en Oracle). Es el mismo log que usa la BD para recuperarse de fallos. Debezium lo lee como un "espía" sin tocar la aplicación.

```
┌─────────────────────────────────────────────────────────────────┐
│  Tu aplicación Spring Boot                                       │
│                                                                  │
│  @Transactional                                                  │
│  public void processPayment(cmd) {                               │
│      paymentRepo.save(payment);          ← INSERT en PAYMENTS   │
│      outboxRepo.save(outboxEvent);       ← INSERT en OUTBOX     │
│  }   └── mismo COMMIT de BD ──┘                                 │
└─────────────────────────────────────────────────────────────────┘
            │
            │  Transaction log de Oracle/PostgreSQL
            ▼
┌─────────────────────────────────────────────────────────────────┐
│  Debezium (proceso separado, no toca tu código)                  │
│                                                                  │
│  "Oye, ha habido un INSERT en la tabla OUTBOX"                   │
│      → Leo el registro nuevo                                     │
│      → Lo publico en Kafka automáticamente                       │
│      → Marco el registro como publicado                          │
└─────────────────────────────────────────────────────────────────┘
            │
            ▼
        Kafka topic: "bank.payments.v1"
```

**¿Por qué no publicar en Kafka directamente desde el código?**

```java
// ❌ El problema de publicar directamente (SIN Outbox + Debezium):
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);          // Paso 1: guarda en BD ✅
    kafkaTemplate.send("payments", event); // Paso 2: publica en Kafka

    // ¿Qué pasa si el pod muere ENTRE el paso 1 y el paso 2?
    // → Pago guardado en BD ✅
    // → Evento NUNCA publicado en Kafka ❌
    // → El resto del sistema no sabe que hubo un pago
    // → Inconsistencia total
}
```

```java
// ✅ Con Outbox Pattern + Debezium:
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);
    outboxRepo.save(outboxEvent);
    // COMMIT atómico: o se guardan LOS DOS o ninguno
    // Aunque el pod muera, Debezium leerá el outbox cuando arranque
    // y publicará el evento pendiente → NUNCA se pierde
}
```

**Analogía sencilla para la entrevista:**
> "Debezium es como un empleado de correos que vigila un buzón (la tabla outbox). Cada vez que alguien deja una carta (INSERT), él la recoge y la envía (publica en Kafka). Si el empleado se va de vacaciones (Debezium cae), cuando vuelve lee todas las cartas pendientes y las envía. Las cartas nunca se pierden porque están físicamente en el buzón (BD)."

---

### ¿Por qué no usar `SELECT FOR UPDATE` (lock de BD) para la race condition del doble clic?

**Tu intuición es correcta y válida.** Un lock de BD SÍ funcionaría. Pero hay trade-offs importantes que el entrevistador querrá escuchar.

#### Opción A — `SELECT FOR UPDATE` en base de datos

```java
@Transactional
public OrderResponse createOrder(String idempotencyKey, OrderRequest request) {

    // Intenta insertar la key con un lock pesimista
    // Si otro hilo ya tiene el lock sobre esta key, este hilo ESPERA
    IdempotencyRecord record = idempotencyRepo
        .findByKeyWithLock(idempotencyKey)  // SELECT ... FOR UPDATE
        .orElse(null);

    if (record != null && record.isCompleted()) {
        return record.getCachedResponse();  // Ya procesado → devuelve lo de antes
    }

    if (record != null && record.isProcessing()) {
        throw new ConflictException("Request already being processed");
    }

    // Primera vez: marcamos como "en proceso"
    idempotencyRepo.save(new IdempotencyRecord(idempotencyKey, "PROCESSING"));

    // Procesamos
    Order order = orderService.create(request);

    // Actualizamos con la respuesta final
    record.complete(OrderResponse.from(order));
    idempotencyRepo.save(record);

    return OrderResponse.from(order);
}
```

```java
// Repository con lock pesimista
public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)   // SELECT ... FOR UPDATE
    @Query("SELECT i FROM IdempotencyRecord i WHERE i.key = :key")
    Optional<IdempotencyRecord> findByKeyWithLock(@Param("key") String key);
}
```

```sql
-- Lo que genera JPA en SQL
SELECT * FROM idempotency_keys WHERE key = 'abc-123' FOR UPDATE;
-- Este SELECT bloquea la fila. Cualquier otro hilo que intente
-- hacer FOR UPDATE sobre la misma fila ESPERARÁ hasta que el primero haga COMMIT
```

**✅ Ventajas del `SELECT FOR UPDATE`:**
- Sin dependencia de Redis (menos infraestructura).
- El lock y la lógica de negocio están en la **misma transacción ACID** → atomicidad perfecta.
- Si el proceso muere a mitad, la transacción hace rollback y libera el lock automáticamente.

**❌ Desventajas:**
- **Contención en BD**: si hay miles de peticiones simultáneas, los hilos se quedan esperando el lock → la BD se convierte en cuello de botella.
- **Timeout de lock**: si la operación tarda mucho, el segundo hilo puede expirar esperando.
- En sistemas con **múltiples instancias** (K8s con 10 pods), todas compiten por locks en la misma BD → escalado horizontal pierde eficiencia.

---

#### Opción B — `SET NX` en Redis

```java
// Redis: atómico, en memoria, O(1), no bloquea hilos de BD
Boolean acquired = redis.opsForValue()
    .setIfAbsent("idem:abc-123", "PROCESSING", Duration.ofSeconds(30));

if (!acquired) {
    throw new ConflictException("Already processing");
}
```

**✅ Ventajas:**
- Extremadamente rápido (microsegundos vs milisegundos de BD).
- No genera contención en la BD.
- Escala horizontalmente sin problema (todos los pods hablan con el mismo Redis Cluster).

**❌ Desventajas:**
- Redis es una **dependencia extra** en tu infraestructura.
- Si Redis cae, pierdes la capacidad de control de idempotencia (aunque puedes tener fallback).
- El lock de Redis y la transacción de BD **no son atómicos entre sí** (dos sistemas distintos).

---

#### ¿Cuándo usar cada uno? — La respuesta para el entrevistador

```
┌──────────────────────────────────────────────────────────────┐
│  VOLUMEN BAJO / SISTEMA SIN REDIS YA INSTALADO               │
│  → SELECT FOR UPDATE es suficiente y más simple              │
│  → Típico en sistemas internos de banca con pocas TPS        │
└──────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────┐
│  ALTO VOLUMEN / MÚLTIPLES INSTANCIAS (K8s) / YA TIENES REDIS │
│  → SET NX en Redis es más eficiente                          │
│  → Típico en APIs públicas o sistemas de pagos de alto TPS   │
└──────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────┐
│  MÁXIMA ROBUSTEZ (banca crítica)                              │
│  → Outbox Pattern + Debezium                                 │
│  → Garantía a nivel de datos, no de red                      │
│  → La idempotencia sobrevive a reinicios, crashes, etc.      │
└──────────────────────────────────────────────────────────────┘
```

> 💬 **Frase para el entrevistador:** *"Para el caso del doble clic de usuario, un `SELECT FOR UPDATE` es perfectamente válido y más sencillo si el volumen lo permite. Lo elegiría en un sistema interno con pocas TPS. Para una API pública de pagos con miles de peticiones simultáneas, prefiero Redis `SET NX` para no generar contención en la base de datos. Y para la garantía más fuerte frente a fallos de infraestructura, el Outbox Pattern es la solución definitiva porque la atomicidad está en la BD, no depende de la red."*

---

### 12. Consumidor Kafka falla — Dead Letter Queue + Retry

**Estrategia de retry con backoff:**

```java
@Bean
public DefaultErrorHandler errorHandler(KafkaTemplate<String, Object> template) {
    // Dead Letter Topic publisher
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
        (record, ex) -> new TopicPartition(record.topic() + ".DLT", record.partition()));

    // Backoff exponencial: 1s, 2s, 4s, 8s (máximo 4 reintentos)
    ExponentialBackOffWithMaxRetries backoff = new ExponentialBackOffWithMaxRetries(4);
    backoff.setInitialInterval(1_000L);
    backoff.setMultiplier(2.0);
    backoff.setMaxInterval(30_000L);

    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backoff);
    
    // No reintentar en errores de negocio (no tienen solución reintentando)
    handler.addNotRetryableExceptions(
        InvalidPaymentException.class,
        InsufficientFundsException.class
    );
    
    return handler;
}
```

**Consumer del DLT para análisis y reprocessing manual:**
```java
@KafkaListener(topics = "payment-events.DLT", groupId = "dlt-processor")
public void processDlt(
    @Payload PaymentCommand command,
    @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
    @Header(KafkaHeaders.EXCEPTION_MESSAGE) String exceptionMessage
) {
    // 1. Alertar al equipo de operaciones
    alertingService.sendAlert("DLT message received", topic, exceptionMessage);
    
    // 2. Persistir para análisis posterior
    dltRepository.save(new DltRecord(command, exceptionMessage, Instant.now()));
    
    // 3. Opcionalmente: UI de backoffice para reprocessing manual
}
```

---

### 13. Esquema de topics Kafka para notificaciones bancarias

**Diseño de topics:**

```
bank.payments.v1          → Eventos de pago (PaymentCreated, PaymentSettled, PaymentFailed)
bank.fraud.alerts.v1      → Alertas de fraude (FraudDetected, TransactionBlocked)
bank.accounts.v1          → Cambios de estado de cuenta (BalanceUpdated, AccountBlocked)
bank.notifications.v1     → Notificaciones ya procesadas listas para enviar
bank.audit.v1             → Stream de auditoría inmutable (append-only, retención larga)

# DLTs
bank.payments.v1.DLT
bank.fraud.alerts.v1.DLT
```

**Criterios de particionado:**

```java
// Clave = accountId → garantiza orden por cuenta (todos los eventos de una cuenta
// van a la misma partición, preservando el orden causal)
kafkaTemplate.send("bank.payments.v1", payment.getAccountId().toString(), event);
```

```
Particiones por topic:
- bank.payments.v1      → 12 particiones (alto volumen)
- bank.fraud.alerts.v1  → 6 particiones  (menor volumen, procesamiento complejo)
- bank.audit.v1         → 24 particiones (nunca se pierde nada, retención: 7 años)
```

**Retención diferenciada:**
```yaml
# bank.audit.v1 → retención regulatoria
retention.ms: 220752000000   # 7 años en ms
cleanup.policy: delete

# bank.notifications.v1 → solo necesitamos los recientes
retention.ms: 604800000      # 7 días
```

---

### 14. Avro + Schema Registry — por qué son críticos

**El problema sin Schema Registry:**
```json
// payment-service publica esto:
{ "accountId": "ES12...", "amount": 100.00, "currency": "EUR" }

// notification-service espera esto (alguien cambió el campo sin avisar):
{ "accountId": "ES12...", "amount": 100.00, "ccy": "EUR" }
// → NullPointerException silencioso en producción
```

**Con Avro + Schema Registry:**

```json
// payment-event.avsc
{
  "type": "record",
  "name": "PaymentCreatedEvent",
  "namespace": "com.bank.payments",
  "fields": [
    {"name": "paymentId", "type": "string"},
    {"name": "accountId", "type": "string"},
    {"name": "amount",    "type": {"type": "bytes", "logicalType": "decimal", "precision": 18, "scale": 2}},
    {"name": "currency",  "type": "string"},
    {"name": "timestamp", "type": {"type": "long", "logicalType": "timestamp-millis"}}
  ]
}
```

```java
// Configuración con Confluent Schema Registry
props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
props.put("schema.registry.url", "https://schema-registry.internal.bank.com");

// Compatibilidad: BACKWARD (nuevos consumers leen mensajes viejos)
// FORWARD (consumers viejos leen mensajes nuevos)
// FULL (ambas) ← recomendado en banca
```

**Ventajas clave:**
- **Contrato explícito y versionado** entre productor y consumidor.
- **Validación en el momento de publicar** (falla el deploy, no producción).
- **Compresión**: Avro es binario, ~60% menos tamaño que JSON.
- **Evolución controlada**: el registry rechaza cambios incompatibles según la política de compatibilidad.

---

## 🗄️ Bases de Datos

---

### 15. Integridad referencial entre Oracle y MongoDB

**La realidad:** No existe integridad referencial nativa entre dos bases de datos distintas. La solución es architectural.

**Estrategia 1 — ID compartido como contrato:**
```java
// Oracle: tabla TRANSACTIONS (ACID, fuente de verdad financiera)
// MongoDB: colección user_behavior (documentos ricos, análítica)

// El transactionId es el contrato entre ambos mundos
UUID transactionId = UUID.randomUUID();

// Persiste en Oracle (transacción financiera crítica)
transactionRepository.save(new Transaction(transactionId, amount, accountId));

// Persiste en MongoDB (datos de contexto para analítica/fraude)
behaviorRepository.save(new UserBehaviorDocument(transactionId, deviceId, geoLocation, sessionData));
```

**Estrategia 2 — Saga de consistencia eventual:**
```java
// Si MongoDB falla, el evento queda en Kafka para reintento
// El dato financiero en Oracle NUNCA se pierde
@Transactional
public void recordTransaction(TransactionRequest req) {
    Transaction tx = oracleRepo.save(new Transaction(req));  // ACID garantizado
    kafkaTemplate.send("transactions-for-analytics",          // Kafka como buffer
        new TransactionAnalyticsEvent(tx.getId(), req.getDeviceInfo()));
}

// MongoDB consumer con retry y DLT
@KafkaListener(topics = "transactions-for-analytics")
public void syncToMongo(TransactionAnalyticsEvent event) {
    mongoRepo.save(UserBehaviorDocument.from(event));
}
```

**Reconciliación periódica:**
```java
// Job nocturno que cruza IDs para detectar inconsistencias
@Scheduled(cron = "0 2 * * *")
public void reconcile() {
    Set<UUID> oracleIds = transactionRepo.findIdsSince(yesterday());
    Set<UUID> mongoIds = behaviorRepo.findIdsSince(yesterday());
    Sets.difference(oracleIds, mongoIds).forEach(id -> alertingService.report("Missing in Mongo", id));
}
```

---

### 16. Estrategia de indexado en tabla de movimientos bancarios

**Escenario:** Tabla `TRANSACTIONS` con 500M de filas. Consultas típicas: por IBAN + rango de fechas.

**Índice compuesto (Oracle / PostgreSQL):**
```sql
-- Orden importa: primero el campo de mayor cardinalidad que filtra más
CREATE INDEX idx_tx_iban_date ON transactions (iban, transaction_date DESC)
    TABLESPACE idx_tablespace;

-- Para consultas de auditoría por estado + fecha
CREATE INDEX idx_tx_status_date ON transactions (status, transaction_date DESC)
    WHERE status IN ('PENDING', 'FAILED');   -- Partial index: solo filas relevantes

-- Para búsqueda por referencia externa (SWIFT/SEPA)
CREATE INDEX idx_tx_external_ref ON transactions (external_reference)
    WHERE external_reference IS NOT NULL;
```

**Particionado de tabla (imprescindible en 500M+ filas):**
```sql
-- PostgreSQL: particionado por rango de fecha
CREATE TABLE transactions (
    id UUID PRIMARY KEY,
    iban VARCHAR(34),
    amount NUMERIC(18,2),
    transaction_date TIMESTAMPTZ,
    status VARCHAR(20)
) PARTITION BY RANGE (transaction_date);

CREATE TABLE transactions_2025 PARTITION OF transactions
    FOR VALUES FROM ('2025-01-01') TO ('2026-01-01');
CREATE TABLE transactions_2026 PARTITION OF transactions
    FOR VALUES FROM ('2026-01-01') TO ('2027-01-01');

-- Los índices se crean por partición automáticamente
```

**Oracle: índices de bitmap para campos de baja cardinalidad:**
```sql
-- status solo tiene ~5 valores distintos: bitmap es más eficiente
CREATE BITMAP INDEX idx_tx_status_bitmap ON transactions (status);
```

**Regla general:**
- Columnas en `WHERE` → en el índice.
- Columnas en `ORDER BY` → al final del índice compuesto.
- Evitar índices en columnas que se actualizan frecuentemente (coste de mantenimiento).
- Revisar execution plans con `EXPLAIN ANALYZE` antes de cada release.

---

### 17. Migraciones de esquema en producción sin downtime

**Herramienta: Flyway (o Liquibase para multi-DB)**

```xml
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>
```

```
src/main/resources/db/migration/
├── V1__create_accounts_table.sql
├── V2__add_iban_column.sql
├── V3__create_transactions_table.sql
└── V4__add_index_iban_date.sql     ← nueva migración
```

**Técnica Expand-Contract para zero-downtime:**

```
FASE 1 — EXPAND (deploy v2 con BD compatible con v1 y v2):
  - Añadir columna nullable: ALTER TABLE transactions ADD COLUMN fee NUMERIC(10,2);
  - v2 escribe en fee, v1 ignora fee (retrocompatible)

FASE 2 — MIGRATE (rellenar datos históricos en background):
  - UPDATE transactions SET fee = 0 WHERE fee IS NULL;
  - Sin bloquear la tabla (batch updates de 1000 rows)

FASE 3 — CONTRACT (una vez v1 retirado):
  - ALTER TABLE transactions ALTER COLUMN fee SET NOT NULL;
  - DROP INDEX antiguo si ya no se usa
```

```java
// Flyway configurado para reparar migraciones fallidas (no en prod automaticamente)
@Bean
public FlywayMigrationStrategy flywayStrategy() {
    return flyway -> {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            flyway.migrate();  // Solo migrate, nunca repair automático en prod
        } else {
            flyway.repair();
            flyway.migrate();
        }
    };
}
```

---

### 18. ¿Cuándo MongoDB en lugar de PostgreSQL en banca?

**MongoDB SÍ en banca cuando:**

| Caso | Motivo |
|---|---|
| Documentos de configuración de productos (tarifas, condiciones) | Estructura variable por producto |
| Logs de eventos de auditoría (append-only) | Documentos ricos, sin updates |
| Perfiles de usuario para personalización | Esquema flexible por segmento |
| Cache de datos consolidados (posición global) | Lectura rápida, desnormalizado |
| Datos de onboarding (KYC documents) | Documentos JSON variables por país |

**MongoDB NO en banca cuando:**
- Transacciones financieras con saldo (necesitas ACID fuerte).
- Cálculos de intereses, liquidaciones, asientos contables.
- Cualquier cosa que un auditor deba cuadrar a céntimo.

**Trazabilidad en MongoDB (para auditores):**
```javascript
// Patrón: colección inmutable de eventos, nunca updates
db.audit_events.insertOne({
    _id: ObjectId(),
    entityType: "PAYMENT",
    entityId: "pay_123",
    action: "STATUS_CHANGE",
    previousValue: { status: "PENDING" },
    newValue: { status: "SETTLED" },
    performedBy: "system:settlement-service",
    timestamp: ISODate("2026-04-28T10:30:00Z"),
    correlationId: "saga_456"
});
// Nunca se modifica este documento: solo inserts → trazabilidad total
```

---

## 🔐 Seguridad

---

### 19. Autenticación y autorización entre microservicios

**Arquitectura en capas:**

```
Internet → [API Gateway] → mTLS → [Microservicios internos]
               ↓
          Valida JWT del cliente (OAuth2 / OIDC con Keycloak)
          Propaga claims relevantes en headers internos
```

**1. OAuth2 + JWT para peticiones originadas por usuarios:**
```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter()))
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/v1/payments/**").hasAuthority("SCOPE_payments:write")
                .requestMatchers("/v1/accounts/**").hasAuthority("SCOPE_accounts:read")
                .anyRequest().authenticated()
            );
        return http.build();
    }
}
```

**2. mTLS para comunicación servicio-a-servicio:**
```yaml
# application.yml en cada microservicio
server:
  ssl:
    enabled: true
    client-auth: need                           # Requiere certificado del cliente
    key-store: classpath:certs/payment-service.p12
    trust-store: classpath:certs/internal-ca.p12

# En Kubernetes: Istio/Linkerd gestiona mTLS automáticamente (service mesh)
```

**3. Token propagation (cuando el usuario es el origen):**
```java
// Feign client que propaga el JWT del usuario actual al servicio downstream
@Bean
public RequestInterceptor jwtPropagationInterceptor() {
    return requestTemplate -> {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            requestTemplate.header("Authorization", "Bearer " + jwtAuth.getToken().getTokenValue());
        }
    };
}
```

---

### 20. Riesgos de seguridad específicos en APIs REST bancarias

| Riesgo | Mitigación |
|---|---|
| **IDOR** (Insecure Direct Object Reference) | Validar que el `accountId` del path pertenece al usuario del JWT. Nunca confiar solo en el ID de la URL. |
| **Replay attacks** | `nonce` + timestamp en cabecera + validación de ventana temporal (±5 min). Idempotency-Key con TTL en Redis. |
| **SQL/NoSQL Injection** | JPA con PreparedStatements (nunca concatenación). Validación de input con Bean Validation. |
| **Mass Assignment** | DTOs explícitos de entrada (nunca exponer la entidad directamente). `@JsonIgnore` en campos sensibles. |
| **Sensitive data exposure** | Enmascarar IBAN/PAN en logs: `ES12****1234`. TLS 1.3 obligatorio. Cifrado en BD para datos PII. |
| **Rate limiting** | API Gateway con límites por cliente/IP. Alertas en picos anómalos (posible credential stuffing). |
| **Broken Authentication** | Tokens de corta vida (15 min access token, 8h refresh). Revocación inmediata en logout. |

```java
// Ejemplo: validación de ownership para evitar IDOR
@GetMapping("/v1/accounts/{accountId}/transactions")
public List<TransactionDto> getTransactions(
    @PathVariable UUID accountId,
    @AuthenticationPrincipal Jwt jwt
) {
    String userId = jwt.getSubject();
    // Validar que la cuenta pertenece al usuario autenticado
    if (!accountService.belongsToUser(accountId, userId)) {
        throw new AccessDeniedException("Account does not belong to authenticated user");
    }
    return transactionService.findByAccount(accountId);
}
```

---

### 21. SWIFT / SEPA / ISO 20022 / XSD — validación y transformación

> Antes de entrar en código, hay que entender QUÉ es cada cosa. En la entrevista esto diferencia a alguien que ha trabajado realmente en banca de alguien que solo ha leído sobre ello.

---

#### ¿Qué es cada estándar? — La base conceptual

**SWIFT** (Society for Worldwide Interbank Financial Telecommunication):
```
Red de comunicación privada entre bancos de todo el mundo.
Cuando tu banco en España envía dinero a un banco en Japón,
el mensaje viaja por la red SWIFT.

Históricamente usaba su propio formato: MT (Message Type)
  MT103 = transferencia individual
  MT202 = transferencia entre bancos
  MT950 = extracto de cuenta

Ahora está migrando a ISO 20022 (deadline: Nov 2025)
```

**SEPA** (Single Euro Payments Area):
```
Sistema de pagos europeo en euros.
Unifica las transferencias entre los 36 países de la zona SEPA.
Usa ISO 20022 desde su creación.

  SCT  = SEPA Credit Transfer     → "te mando dinero"
  SDD  = SEPA Direct Debit        → "me autorizas a cobrarme"
  SCT Inst = SEPA Instant         → en menos de 10 segundos, 24/7
```

**ISO 20022**:
```
El ESTÁNDAR INTERNACIONAL que define el lenguaje común.
No es una red, es un idioma.
Tanto SWIFT como SEPA hablan este idioma.

Define los mensajes en XML con nombres crípticos:
  pain.001 = Payment Initiation         (el cliente pide una transferencia)
  pain.002 = Payment Status Report      (el banco responde: OK / KO)
  pain.008 = Direct Debit Initiation    (cobro domiciliado)
  camt.053 = Bank to Customer Statement (extracto de cuenta)
  camt.054 = Debit/Credit Notification  (aviso de cargo/abono)
  pacs.008 = Customer Credit Transfer   (entre bancos, core del sistema)
```

**XSD** (XML Schema Definition):
```
El "contrato" que define la estructura exacta del XML.
Define qué campos son obligatorios, sus tipos, longitudes máximas,
valores permitidos, etc.

Si el XML no cumple el XSD → el banco receptor lo rechaza.
No es opcional: es el estándar regulatorio.
```

---

#### Cómo se ve un mensaje real ISO 20022 (pain.001)

Cuando un cliente de banca corporativa quiere hacer una transferencia SEPA, su ERP (SAP, etc.) genera este XML:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.001.001.09">
  <CstmrCdtTrfInitn>                          <!-- CustomerCreditTransferInitiation -->

    <GrpHdr>                                  <!-- Group Header: metadatos del lote -->
      <MsgId>CORP-20260428-001</MsgId>         <!-- ID único del mensaje -->
      <CreDtTm>2026-04-28T10:30:00</CreDtTm>
      <NbOfTxs>2</NbOfTxs>                    <!-- Cuántas transferencias hay en este lote -->
      <CtrlSum>1500.00</CtrlSum>              <!-- Suma total (validación de integridad) -->
      <InitgPty>
        <Nm>ACME Corporation S.A.</Nm>
      </InitgPty>
    </GrpHdr>

    <PmtInf>                                  <!-- Payment Information: un bloque por ordenante -->
      <PmtInfId>PMTINF-001</PmtInfId>
      <PmtMtd>TRF</PmtMtd>                    <!-- TRF = Transfer -->
      <ReqdExctnDt>
        <Dt>2026-04-29</Dt>                   <!-- Fecha de ejecución pedida -->
      </ReqdExctnDt>

      <Dbtr>                                  <!-- Debtor = el que paga -->
        <Nm>ACME Corporation S.A.</Nm>
      </Dbtr>
      <DbtrAcct>
        <Id><IBAN>ES9121000418450200051332</IBAN></Id>
      </DbtrAcct>
      <DbtrAgt>                               <!-- Banco del ordenante -->
        <FinInstnId><BICFI>CAIXESBBXXX</BICFI></FinInstnId>
      </DbtrAgt>

      <CdtTrfTxInf>                           <!-- Una transferencia individual -->
        <PmtId>
          <EndToEndId>E2E-INV-2026-0042</EndToEndId>  <!-- ID de extremo a extremo (trazabilidad) -->
        </PmtId>
        <Amt>
          <InstdAmt Ccy="EUR">1000.00</InstdAmt>
        </Amt>
        <CdtrAgt>                             <!-- Banco del beneficiario -->
          <FinInstnId><BICFI>BBVAESMMXXX</BICFI></FinInstnId>
        </CdtrAgt>
        <Cdtr>                                <!-- Creditor = el que cobra -->
          <Nm>Proveedor S.L.</Nm>
        </Cdtr>
        <CdtrAcct>
          <Id><IBAN>ES7620770024003102575766</IBAN></Id>
        </CdtrAcct>
        <RmtInf>
          <Ustrd>Factura INV-2026-0042</Ustrd>  <!-- Concepto de la transferencia -->
        </RmtInf>
      </CdtTrfTxInf>

      <!-- Aquí iría la segunda transferencia del lote -->

    </PmtInf>
  </CstmrCdtTrfInitn>
</Document>
```

---

#### El flujo completo en tu sistema — arquitectura real

```
ERP del cliente (SAP / Oracle Financials)
        │
        │ genera pain.001.xml y lo envía por SFTP o API
        ▼
┌──────────────────────────────────────────────────────┐
│  integration-gateway (tu microservicio)              │
│                                                      │
│  1. Recibe el XML                                    │
│  2. Valida contra XSD          (¿está bien formado?) │
│  3. Valida reglas de negocio   (¿tiene sentido?)     │
│  4. Transforma → modelo interno (Pain001Mapper)      │
│  5. Publica en Kafka                                 │
└──────────────────────────────────────────────────────┘
        │
        ▼
Kafka topic: "bank.payment-initiations.v1"
        │
        ├──→ [payment-execution-service]  → ejecuta las transferencias
        ├──→ [fraud-service]              → analiza patrones del lote
        └──→ [notification-service]       → avisa al cliente del estado
```

---

#### Paso 1 — Validación XSD (¿el XML tiene la estructura correcta?)

```
src/main/resources/
└── xsd/
    ├── pain.001.001.09.xsd    ← descargas de iso20022.org o del Banco de España
    ├── pain.002.001.10.xsd
    └── camt.053.001.08.xsd
```

```java
@Service
public class ISO20022MessageValidator {

    // Un Schema por tipo de mensaje — se crea una vez al arrancar (es caro de construir)
    private final Map<String, Schema> schemas = new HashMap<>();

    @PostConstruct
    public void loadSchemas() throws SAXException {
        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);

        // Cargamos todos los XSD al arrancar, no en cada validación
        schemas.put("pain.001", factory.newSchema(
            new StreamSource(getClass().getResourceAsStream("/xsd/pain.001.001.09.xsd"))));
        schemas.put("pain.002", factory.newSchema(
            new StreamSource(getClass().getResourceAsStream("/xsd/pain.002.001.10.xsd"))));
        schemas.put("camt.053", factory.newSchema(
            new StreamSource(getClass().getResourceAsStream("/xsd/camt.053.001.08.xsd"))));
    }

    public ValidationResult validate(String xmlMessage, String messageType) {
        Schema schema = schemas.get(messageType);
        if (schema == null) {
            return ValidationResult.invalid("Unknown message type: " + messageType);
        }

        // Collector de TODOS los errores (no solo el primero)
        List<String> errors = new ArrayList<>();
        try {
            Validator validator = schema.newValidator();

            // Por defecto para en el primer error — esto recoge todos
            validator.setErrorHandler(new ErrorHandler() {
                @Override
                public void warning(SAXParseException e) {
                    errors.add("WARNING line " + e.getLineNumber() + ": " + e.getMessage());
                }
                @Override
                public void error(SAXParseException e) {
                    errors.add("ERROR line " + e.getLineNumber() + ": " + e.getMessage());
                }
                @Override
                public void fatalError(SAXParseException e) throws SAXException {
                    errors.add("FATAL line " + e.getLineNumber() + ": " + e.getMessage());
                    throw e;
                }
            });

            validator.validate(new StreamSource(new StringReader(xmlMessage)));

        } catch (SAXException | IOException e) {
            errors.add(e.getMessage());
        }

        return errors.isEmpty()
            ? ValidationResult.valid()
            : ValidationResult.invalid(errors);
    }
}
```

**¿Qué detecta el XSD?** Por ejemplo:
```xml
<!-- El XSD de pain.001 dice que InstdAmt máximo son 18 dígitos con 2 decimales -->
<!-- Si alguien manda esto: -->
<InstdAmt Ccy="EUR">99999999999999999999.99</InstdAmt>
<!-- El validator lanza: "Value '99999...' is not valid for type 'ActiveOrHistoricCurrencyAndAmount'" -->

<!-- O si falta un campo obligatorio como EndToEndId: -->
<!-- "The content of element 'PmtId' is not complete. One of '{EndToEndId}' is expected" -->
```

---

#### Paso 2 — Validación de reglas de negocio (lo que el XSD NO puede validar)

El XSD valida la **estructura**, pero hay reglas de negocio que son lógicas, no estructurales:

```java
@Service
public class Pain001BusinessValidator {

    public List<String> validate(CustomerCreditTransferInitiationV09 pain001) {
        List<String> errors = new ArrayList<>();
        GroupHeader85 header = pain001.getCstmrCdtTrfInitn().getGrpHdr();

        // Regla 1: El número de transacciones declarado debe coincidir con las reales
        int declaredCount = Integer.parseInt(header.getNbOfTxs());
        int actualCount = pain001.getCstmrCdtTrfInitn().getPmtInf()
            .stream().mapToInt(p -> p.getCdtTrfTxInf().size()).sum();
        if (declaredCount != actualCount) {
            errors.add("NbOfTxs mismatch: declared=" + declaredCount + " actual=" + actualCount);
        }

        // Regla 2: La suma de control debe cuadrar con la suma real
        BigDecimal declaredSum = header.getCtrlSum();
        BigDecimal actualSum = pain001.getCstmrCdtTrfInitn().getPmtInf().stream()
            .flatMap(p -> p.getCdtTrfTxInf().stream())
            .map(tx -> tx.getAmt().getInstdAmt().getValue())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (declaredSum.compareTo(actualSum) != 0) {
            errors.add("CtrlSum mismatch: declared=" + declaredSum + " actual=" + actualSum);
        }

        // Regla 3: La fecha de ejecución no puede ser pasada
        pain001.getCstmrCdtTrfInitn().getPmtInf().forEach(pmtInf -> {
            LocalDate requestedDate = pmtInf.getReqdExctnDt().getDt()
                .toGregorianCalendar().toZonedDateTime().toLocalDate();
            if (requestedDate.isBefore(LocalDate.now())) {
                errors.add("ReqdExctnDt is in the past: " + requestedDate);
            }
        });

        // Regla 4: Los IBANs deben ser válidos (algoritmo Mod-97)
        pain001.getCstmrCdtTrfInitn().getPmtInf().forEach(pmtInf -> {
            pmtInf.getCdtTrfTxInf().forEach(tx -> {
                String iban = tx.getCdtrAcct().getId().getIBAN();
                if (!IbanValidator.isValid(iban)) {
                    errors.add("Invalid creditor IBAN: " + iban);
                }
            });
        });

        return errors;
    }
}
```

---

#### Paso 3 — Transformación XML → Java con JAXB

**¿Qué es JAXB?** Java Architecture for XML Binding. Convierte automáticamente el XML en objetos Java y viceversa. Los nombres de clases como `CustomerCreditTransferInitiationV09` o `CreditTransferTransaction39` vienen del estándar ISO 20022 — no los inventas tú, los generas desde el XSD.

**Generar las clases Java desde el XSD:**
```bash
# Maven genera las clases automáticamente desde el XSD
# Plugin en pom.xml:
<plugin>
    <groupId>org.jvnet.jaxb</groupId>
    <artifactId>jaxb-maven-plugin</artifactId>
    <executions>
        <execution>
            <goals><goal>generate</goal></goals>
            <configuration>
                <schemaDirectory>src/main/resources/xsd</schemaDirectory>
                <generateDirectory>target/generated-sources/jaxb</generateDirectory>
                <packageName>com.bank.iso20022.pain001</packageName>
            </configuration>
        </execution>
    </executions>
</plugin>

# Tras mvn generate-sources tienes automáticamente:
# CustomerCreditTransferInitiationV09.java
# GroupHeader85.java
# PaymentInstruction40.java
# CreditTransferTransaction39.java
# etc. (decenas de clases generadas)
```

**Deserializar XML → objeto Java:**
```java
@Service
public class Pain001Parser {

    private final JAXBContext jaxbContext;

    public Pain001Parser() throws JAXBException {
        // JAXBContext es caro de crear → se crea una vez, es thread-safe
        this.jaxbContext = JAXBContext.newInstance(Document.class);
    }

    public CustomerCreditTransferInitiationV09 parse(String xmlMessage) throws JAXBException {
        Unmarshaller unmarshaller = jaxbContext.createUnmarshaller();
        Document document = (Document) unmarshaller.unmarshal(
            new StringReader(xmlMessage));
        return document.getCstmrCdtTrfInitn();
    }
}
```

**Transformar el objeto ISO 20022 → tu modelo de dominio:**
```java
@Service
public class Pain001Mapper {

    public List<PaymentInstruction> fromISO20022(CustomerCreditTransferInitiationV09 pain001) {
        List<PaymentInstruction> instructions = new ArrayList<>();

        // Un pain.001 puede tener MÚLTIPLES bloques PmtInf (lotes de pagos)
        for (PaymentInstruction40 pmtInf : pain001.getPmtInf()) {

            String debtorIban = pmtInf.getDbtrAcct().getId().getIBAN();
            String debtorBic  = pmtInf.getDbtrAgt().getFinInstnId().getBICFI();

            // Y cada bloque tiene MÚLTIPLES transacciones
            for (CreditTransferTransaction39 tx : pmtInf.getCdtTrfTxInf()) {
                instructions.add(PaymentInstruction.builder()
                    .messageId(pain001.getGrpHdr().getMsgId())
                    .endToEndId(tx.getPmtId().getEndToEndId())
                    .amount(tx.getAmt().getInstdAmt().getValue())
                    .currency(tx.getAmt().getInstdAmt().getCcy())
                    .debtorIban(debtorIban)
                    .debtorBic(debtorBic)
                    .creditorIban(tx.getCdtrAcct().getId().getIBAN())
                    .creditorBic(tx.getCdtrAgt().getFinInstnId().getBICFI())
                    .creditorName(tx.getCdtr().getNm())
                    .concept(tx.getRmtInf().getUstrd())
                    .requestedExecutionDate(
                        pmtInf.getReqdExctnDt().getDt()
                            .toGregorianCalendar().toZonedDateTime().toLocalDate()
                    )
                    .build()
                );
            }
        }
        return instructions;
    }
}
```

---

#### El orquestador — junta todo el flujo

```java
@Service
@RequiredArgsConstructor
public class PaymentInitiationOrchestrator {

    private final ISO20022MessageValidator xsdValidator;
    private final Pain001Parser parser;
    private final Pain001BusinessValidator businessValidator;
    private final Pain001Mapper mapper;
    private final KafkaTemplate<String, PaymentInstruction> kafkaTemplate;

    public InitiationResult process(String xmlMessage) {

        // 1. Detectar el tipo de mensaje (del namespace del XML)
        String messageType = detectMessageType(xmlMessage);  // "pain.001"

        // 2. Validar estructura XSD
        ValidationResult xsdResult = xsdValidator.validate(xmlMessage, messageType);
        if (!xsdResult.isValid()) {
            return InitiationResult.rejected("XSD validation failed", xsdResult.getErrors());
        }

        // 3. Parsear XML → objeto Java
        CustomerCreditTransferInitiationV09 pain001;
        try {
            pain001 = parser.parse(xmlMessage);
        } catch (JAXBException e) {
            return InitiationResult.rejected("Parse error", List.of(e.getMessage()));
        }

        // 4. Validar reglas de negocio
        List<String> businessErrors = businessValidator.validate(pain001);
        if (!businessErrors.isEmpty()) {
            return InitiationResult.rejected("Business validation failed", businessErrors);
        }

        // 5. Transformar a modelo de dominio
        List<PaymentInstruction> instructions = mapper.fromISO20022(pain001);

        // 6. Publicar cada instrucción en Kafka
        instructions.forEach(instruction ->
            kafkaTemplate.send(
                "bank.payment-initiations.v1",
                instruction.getDebtorIban(),   // Key = IBAN deudor → misma partición por cuenta
                instruction
            )
        );

        return InitiationResult.accepted(instructions.size() + " payments queued");
    }

    private String detectMessageType(String xml) {
        // El namespace del XML dice qué tipo de mensaje es
        // urn:iso:std:iso:20022:tech:xsd:pain.001.001.09 → "pain.001"
        if (xml.contains("pain.001")) return "pain.001";
        if (xml.contains("pain.002")) return "pain.002";
        if (xml.contains("camt.053")) return "camt.053";
        throw new UnsupportedMessageTypeException("Cannot determine message type");
    }
}
```

---

#### El mensaje de respuesta — pain.002 (Status Report)

Cuando el banco procesa el pago, responde con un `pain.002`:

```xml
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.002.001.10">
  <CstmrPmtStsRpt>
    <GrpHdr>
      <MsgId>BANK-STATUS-20260428-001</MsgId>
      <CreDtTm>2026-04-28T11:00:00</CreDtTm>
    </GrpHdr>
    <OrgnlGrpInfAndSts>
      <OrgnlMsgId>CORP-20260428-001</OrgnlMsgId>  <!-- Referencia al pain.001 original -->
      <OrgnlMsgNmId>pain.001.001.09</OrgnlMsgNmId>
      <GrpSts>PART</GrpSts>                       <!-- PART = procesado parcialmente -->
    </OrgnlGrpInfAndSts>
    <TxInfAndSts>
      <OrgnlEndToEndId>E2E-INV-2026-0042</OrgnlEndToEndId>
      <TxSts>ACCP</TxSts>                         <!-- ACCP = Accepted -->
    </TxInfAndSts>
    <TxInfAndSts>
      <OrgnlEndToEndId>E2E-INV-2026-0043</OrgnlEndToEndId>
      <TxSts>RJCT</TxSts>                         <!-- RJCT = Rejected -->
      <StsRsnInf>
        <Rsn><Cd>AC01</Cd></Rsn>                  <!-- AC01 = IBAN incorrecto -->
        <AddtlInf>IncorrectAccountNumber</AddtlInf>
      </StsRsnInf>
    </TxInfAndSts>
  </CstmrPmtStsRpt>
</Document>
```

**Códigos de estado ISO 20022 más comunes (los pregunta el entrevistador):**

| Código | Significado |
|---|---|
| `ACCP` | Accepted — pago aceptado |
| `ACSC` | Accepted Settlement Completed — liquidado |
| `RJCT` | Rejected — rechazado |
| `PDNG` | Pending — pendiente |
| `AC01` | Error: IBAN del beneficiario incorrecto |
| `AM04` | Error: fondos insuficientes |
| `BE01` | Error: el nombre no coincide con el IBAN |
| `FF01` | Error: formato de fichero inválido |

---

#### ¿Cómo llega físicamente el mensaje XML a tu sistema?

Esta es la pregunta que más se olvida explicar y la que más curiosidad genera. Hay **4 canales reales** por los que puede llegar:

---

##### Canal 1 — SFTP (el más común en banca corporativa legacy)

```
El ERP del cliente (SAP, Oracle Financials...)
    │
    │  Genera el fichero: pagos_20260428.xml
    │  Lo deposita en una carpeta SFTP pactada
    │
    ▼
Servidor SFTP del banco  (carpeta: /incoming/corp-client-001/)
    │
    │  Tu microservicio tiene un job que cada X minutos
    │  escanea esa carpeta, descarga los ficheros nuevos
    │  y los procesa
    ▼
Tu integration-gateway
```

```java
// Job que escanea la carpeta SFTP cada 60 segundos
@Component
public class SftpInboundPoller {

    @Autowired
    private SftpClient sftpClient;

    @Autowired
    private PaymentInitiationOrchestrator orchestrator;

    @Scheduled(fixedDelay = 60_000)  // cada 60 segundos
    public void pollSftpDirectory() {
        List<SftpFile> files = sftpClient.listFiles("/incoming/corp-client-001/");

        for (SftpFile file : files) {
            if (!file.getName().endsWith(".xml")) continue;

            try {
                String xmlContent = sftpClient.downloadAsString(file.getPath());

                // Procesar el XML
                InitiationResult result = orchestrator.process(xmlContent);

                if (result.isAccepted()) {
                    // Mover a carpeta de procesados
                    sftpClient.move(file.getPath(), "/processed/" + file.getName());
                } else {
                    // Mover a carpeta de errores + generar pain.002 de rechazo
                    sftpClient.move(file.getPath(), "/errors/" + file.getName());
                    generateRejectionReport(file.getName(), result.getErrors());
                }

            } catch (Exception e) {
                log.error("Failed to process file: {}", file.getName(), e);
                // NO borrar el fichero → se reintentará en el siguiente ciclo
            }
        }
    }
}
```

**¿Por qué SFTP?** Porque los ERPs corporativos (SAP lleva décadas así) generan ficheros batch. El cliente no hace una llamada API por cada pago — genera un fichero con 500 pagos a las 23:00 y lo deposita. Es el modelo "lote nocturno" típico de banca corporativa.

---

##### Canal 2 — API REST (el moderno, cada vez más común)

```
App del cliente / ERP moderno / Fintech
    │
    │  POST /v1/payment-initiations
    │  Content-Type: application/xml
    │  Authorization: Bearer <jwt>
    │  Body: <el XML pain.001>
    │
    ▼
Tu integration-gateway (controller HTTP normal)
```

```java
@RestController
@RequestMapping("/v1/payment-initiations")
public class PaymentInitiationController {

    @Autowired
    private PaymentInitiationOrchestrator orchestrator;

    // Recibe el XML directamente en el body
    @PostMapping(
        consumes = MediaType.APPLICATION_XML_VALUE,   // ← acepta XML, no JSON
        produces = MediaType.APPLICATION_JSON_VALUE   // ← responde JSON
    )
    public ResponseEntity<InitiationResult> initiate(
        @RequestBody String xmlBody,                  // el pain.001 completo
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @RequestHeader("X-Client-Id") String clientId
    ) {
        InitiationResult result = orchestrator.process(xmlBody);

        if (result.isAccepted()) {
            return ResponseEntity.accepted().body(result);   // 202 Accepted
        } else {
            return ResponseEntity.badRequest().body(result); // 400 con los errores
        }
    }
}
```

**¿Por qué 202 Accepted y no 200 OK?**
Porque el pago no se ejecuta en el momento — se encola en Kafka. El `202 Accepted` significa "recibí tu petición y la estoy procesando, pero aún no está hecha". El cliente luego consulta el estado con otro endpoint o recibe el `pain.002` de respuesta.

---

##### Canal 3 — MQ (Message Queue) — IBM MQ / ActiveMQ

```
Sistema legacy del banco central o cámara de compensación
    │
    │  Publica mensaje XML en una cola IBM MQ
    │  (muy común en infraestructura bancaria de los 90-2000)
    │
    ▼
Tu integration-gateway consume de la cola MQ
```

```java
// Spring Integration con IBM MQ
@Component
public class MqInboundAdapter {

    @JmsListener(destination = "BANK.INCOMING.PAYMENTS.QUEUE",
                 containerFactory = "ibmMqListenerFactory")
    public void onMessage(String xmlMessage,
                          @Header("JMSMessageID") String messageId) {
        log.info("Received MQ message: {}", messageId);
        orchestrator.process(xmlMessage);
    }
}
```

---

##### Canal 4 — SWIFT Alliance / SWIFTNet (el de los bancos grandes)

```
Este es el canal para transferencias internacionales reales entre bancos.
No es algo que configure tú directamente — el banco tiene una
infraestructura SWIFT dedicada (SWIFT Alliance Gateway).

Banco origen (Japón)
    │
    │  mensaje MT103 o pacs.008 (ISO 20022)
    │  viaja por la red privada SWIFTNet
    │
    ▼
SWIFT Alliance Gateway del banco receptor (España)
    │
    │  Convierte el mensaje a un fichero/evento
    │  Lo deposita en una cola interna o carpeta
    │
    ▼
Tu integration-gateway lo consume
(igual que SFTP o MQ, según cómo esté configurada la integración)
```

---

##### El cuadro completo de cómo llega según el origen

```
┌─────────────────────────────────────────────────────────────────┐
│  ¿QUIÉN envía?              ¿POR DÓNDE llega?                   │
├─────────────────────────────────────────────────────────────────┤
│  ERP corporativo (SAP)    → SFTP (fichero batch nocturno)       │
│  App fintech / moderna    → REST API (tiempo real)              │
│  Sistema legacy del banco → IBM MQ / ActiveMQ                   │
│  Otro banco (nacional)    → SEPA: a través del Banco de España  │
│  Otro banco (internacional)→ SWIFT Alliance Gateway             │
└─────────────────────────────────────────────────────────────────┘
              │
              │  (cualquiera de los 4 canales)
              ▼
     Tu integration-gateway
              │
              │  siempre hace lo mismo:
              │  valida XSD → valida negocio → mapea → Kafka
              ▼
     El resto de tu sistema solo habla JSON + Kafka
     y no sabe nada del canal por el que llegó el mensaje
```

---

##### ¿Qué decirle al entrevistador?

> *"El XML puede llegar por varios canales según el origen. Para clientes corporativos con ERP como SAP, lo más habitual es SFTP: el cliente genera un fichero batch con todos sus pagos del día y lo deposita en una carpeta SFTP pactada — nosotros tenemos un job que la escanea periódicamente. Para integraciones más modernas con fintechs o APIs propias, lo recibimos directamente en un endpoint REST con `Content-Type: application/xml`. Para sistemas legacy internos del banco, puede venir de una cola IBM MQ. Y para transferencias internacionales reales, viene de la infraestructura SWIFT Alliance del banco, que es una capa de red privada dedicada que nosotros no gestionamos directamente."*

> *"La clave del diseño es que mi `integration-gateway` abstrae el canal de entrada — independientemente de si el XML llegó por SFTP, REST o MQ, el procesamiento es idéntico: validar XSD, validar negocio, mapear a dominio interno, publicar en Kafka. El resto del sistema no sabe ni le importa cómo llegó el mensaje."*



```
integration-gateway/
└── src/main/
    ├── java/com/bank/integration/
    │   ├── controller/
    │   │   └── PaymentInitiationController.java   ← recibe el XML por REST o SFTP
    │   ├── service/
    │   │   ├── PaymentInitiationOrchestrator.java
    │   │   ├── ISO20022MessageValidator.java
    │   │   ├── Pain001Parser.java
    │   │   ├── Pain001BusinessValidator.java
    │   │   └── Pain001Mapper.java
    │   └── domain/
    │       └── PaymentInstruction.java            ← tu modelo interno, limpio
    └── resources/
        └── xsd/
            ├── pain.001.001.09.xsd                ← descargado de iso20022.org
            ├── pain.002.001.10.xsd
            └── camt.053.001.08.xsd
```

---

#### ¿Qué decirle al entrevistador? — Guión

> *"ISO 20022 es el estándar internacional de mensajería financiera que usa XML. SWIFT y SEPA lo utilizan. Los mensajes tienen nombres como `pain.001` para iniciar transferencias o `camt.053` para extractos. Cada tipo de mensaje tiene un XSD que define su contrato estructural."*

> *"Mi capa de integración tiene tres pasos: primero valido el XML contra el XSD para garantizar que está bien formado — esto lo hace un `javax.xml.validation.Validator` con el XSD cargado en memoria al arrancar. Segundo, aplico validaciones de negocio que el XSD no puede hacer: que la suma de control cuadre, que los IBANs sean válidos, que la fecha no sea pasada. Tercero, uso JAXB para deserializar el XML en objetos Java generados automáticamente desde el XSD, y los mapeo a mi modelo de dominio interno limpio."*

> *"El modelo de dominio interno es importante: el resto de microservicios no conocen ISO 20022. Solo el `integration-gateway` habla XML. El resto hablan JSON sobre Kafka. Esto me permite cambiar la versión del estándar (pain.001.001.09 → pain.001.001.12) sin tocar ningún otro servicio."*

---

## ⚡ Rendimiento y Baja Latencia

---

### 22. Perfilado de un microservicio Spring Boot con picos de latencia

**Proceso de investigación por capas:**

```
1. SÍNTOMA: latencia p99 > 500ms en /v1/payments
2. MÉTRICAS: Grafana + Micrometer → ¿CPU? ¿Memoria? ¿GC pauses? ¿DB pool exhausted?
3. TRAZAS:   Jaeger/Zipkin → ¿En qué span está el tiempo? ¿DB? ¿Kafka? ¿External API?
4. PROFILER: async-profiler (flame graph) → ¿Qué método consume CPU/threads?
```

**Micrometer + Prometheus + Grafana:**
```java
@Bean
MeterRegistryCustomizer<MeterRegistry> metricsCommonTags() {
    return registry -> registry.config().commonTags(
        "service", "payment-service",
        "env", environment.getActiveProfiles()[0]
    );
}

// Custom metric para tiempos de negocio
@Timed(value = "payment.processing.time", percentiles = {0.5, 0.95, 0.99})
public PaymentResponse processPayment(PaymentRequest req) { ... }
```

**Distributed Tracing con OpenTelemetry:**
```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-otel</artifactId>
</dependency>
```

```yaml
management:
  tracing:
    sampling:
      probability: 0.1   # 10% en prod (100% en pre-prod para investigar)
  otlp:
    tracing:
      endpoint: http://otel-collector:4318/v1/traces
```

**Causas comunes de picos de latencia en banca y soluciones:**

| Causa | Diagnóstico | Solución |
|---|---|---|
| GC Stop-the-World | `jstat -gcutil` / `GC logs` | ZGC / Shenandoah, ajustar heap |
| Connection pool agotado | `HikariCP metrics` en Grafana | Aumentar pool, revisar conexiones lentas |
| Lock contention en DB | `pg_stat_activity` / AWR Oracle | Reducir tiempo de transacción, índices |
| N+1 queries | `datasource-proxy` conteo de queries | FETCH JOIN / EntityGraph |
| Thread pool saturado | `actuator/metrics/executor.*` | Ajustar `server.tomcat.threads.max` |

---

### 23. Caching en APIs de alta frecuencia — Redis, Caffeine

**Estrategia multicapa:**

```
Request → [Caffeine L1 (in-memory, <1ms)] → HIT → Response
              ↓ MISS
          [Redis L2 (distributed, ~1-5ms)] → HIT → Response + repopula L1
              ↓ MISS
          [Base de Datos] → Response + repopula Redis + Caffeine
```

**Caffeine (L1, local, por instancia):**
```java
@Bean
public CacheManager cacheManager() {
    CaffeineCacheManager manager = new CaffeineCacheManager("exchangeRates", "accountLimits");
    manager.setCaffeine(Caffeine.newBuilder()
        .maximumSize(1_000)
        .expireAfterWrite(30, TimeUnit.SECONDS)   // Datos financieros: TTL corto
        .recordStats()                             // Para monitorizar hit rate
    );
    return manager;
}
```

**Redis (L2, distribuido, compartido entre instancias):**
```java
@Cacheable(value = "exchangeRates", key = "#currency", unless = "#result == null")
public ExchangeRate getExchangeRate(String currency) {
    return externalFxService.fetchRate(currency);
}

@CacheEvict(value = "exchangeRates", key = "#currency")
public void invalidateRate(String currency) { }
```

**Evitar Cache Stampede (problema: expiración masiva simultánea):**
```java
// Probabilistic Early Expiration: renovar antes de que expire, probabilísticamente
public ExchangeRate getWithJitter(String currency) {
    String key = "rate:" + currency;
    ExchangeRate cached = redis.get(key);
    
    if (cached != null) {
        long ttl = redis.ttl(key);
        // Si queda < 10% del TTL, con probabilidad 50% renovar anticipadamente
        if (ttl < 30 && Math.random() < 0.5) {
            refreshAsync(currency);  // Renovación en background, no bloquea
        }
        return cached;
    }
    return fetchAndCache(currency);
}
```

**Evitar Stale Data en datos financieros críticos:**
- Saldo de cuenta: **NO cachear** (o TTL < 5 segundos con invalidación por evento).
- Tipo de cambio: cachear con TTL de 30s (aceptable para la mayoría de productos).
- Límites de tarjeta: cachear con invalidación explícita tras cada transacción.

---

### 24. Servicio con 10.000 TPS y SLA < 50ms p99

**Diseño:**

```
[Load Balancer]
      ↓
[payment-service x N instancias] → Stateless (escala horizontal)
      ↓
[Redis Cluster]   → Estado en vuelo, idempotency keys
      ↓
[Oracle RAC / PostgreSQL con PgBouncer] → Pool de conexiones optimizado
      ↓
[Kafka]           → Persistencia asíncrona de eventos
```

**Configuraciones críticas:**

```yaml
# HikariCP: pool calibrado para 10k TPS
spring:
  datasource:
    hikari:
      maximum-pool-size: 50          # (TPS / instancias) * latencia_media_db
      minimum-idle: 10
      connection-timeout: 5000       # Falla rápido si no hay conexión disponible
      max-lifetime: 1800000

# Tomcat threads para Spring MVC
server:
  tomcat:
    threads:
      max: 400
      min-spare: 50
    accept-count: 100
```

```java
// Operaciones de BD asíncronas para maximizar throughput
@Async("paymentExecutor")
public CompletableFuture<Void> persistAsync(Payment payment) {
    paymentRepository.save(payment);
    return CompletableFuture.completedFuture(null);
}

@Bean("paymentExecutor")
public Executor paymentExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(50);
    executor.setMaxPoolSize(200);
    executor.setQueueCapacity(1000);
    executor.setThreadNamePrefix("payment-async-");
    return executor;
}
```

**Benchmark y validación:**
```yaml
# Gatling o k6 en CI para validar SLA antes de cada release
stages:
  - target: 10000    # ramp up a 10k TPS en 60s
    duration: 60s
  - target: 10000    # mantener 10k TPS durante 5 minutos
    duration: 300s

thresholds:
  http_req_duration:
    - "p(99)<50"     # p99 < 50ms
  http_req_failed:
    - "rate<0.001"   # < 0.1% error rate
```

---

## 🧪 Calidad y Testing

---

### 25. Testing con Kafka + Oracle en CI/CD — Testcontainers

```xml
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>kafka</artifactId>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>oracle-xe</artifactId>
    <scope>test</scope>
</dependency>
```

```java
@SpringBootTest
@Testcontainers
class PaymentIntegrationTest {

    @Container
    static KafkaContainer kafka = new KafkaContainer(
        DockerImageName.parse("confluentinc/cp-kafka:7.5.0")
    );

    @Container
    static OracleContainer oracle = new OracleContainer(
        DockerImageName.parse("gvenzl/oracle-xe:21-slim")
    );

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("spring.datasource.url", oracle::getJdbcUrl);
        registry.add("spring.datasource.username", oracle::getUsername);
        registry.add("spring.datasource.password", oracle::getPassword);
    }

    @Test
    void shouldPublishEventAfterPaymentCreation() {
        // Given
        PaymentRequest request = new PaymentRequest("ES12...", BigDecimal.TEN, "EUR");
        
        // When
        paymentService.createPayment(request);
        
        // Then: verificar que el evento llegó a Kafka
        ConsumerRecord<String, PaymentCreatedEvent> record = 
            KafkaTestUtils.getSingleRecord(consumer, "bank.payments.v1", Duration.ofSeconds(10));
        
        assertThat(record.value().getAmount()).isEqualByComparingTo(BigDecimal.TEN);
    }
}
```

**Mantener los tests rápidos:**
- `@Container static` → un único contenedor compartido entre todos los tests de la clase.
- `@SpringBootTest` solo en tests de integración reales; el grueso de tests son unitarios puros.
- Pipeline separado: unitarios en cada PR (rápidos), integración en nightly o en merge a main.
- `@MockBean` para dependencias externas en tests que no las prueban.

---

### 26. Test de contrato (Pact) vs Test de integración clásico

| | Test de integración clásico | Test de contrato (Pact) |
|---|---|---|
| **Quién lo levanta** | Ambos servicios reales (o stubs manuales) | Cada servicio corre sus tests de forma independiente |
| **Velocidad** | Lento (infraestructura real) | Rápido (sin infraestructura compartida) |
| **Qué verifica** | El sistema completo funciona | El contrato entre dos servicios es compatible |
| **Mantenimiento** | Alto (rompe con cualquier cambio) | Solo rompe cuando cambia el contrato |
| **Detección de roturas** | En el entorno de integración | En el build de cada servicio, antes de deploy |

**Flujo con Pact:**

```
1. Consumer (notification-service) define qué espera del producer (payment-service):
   → Genera un "pact file" (JSON con el contrato esperado)

2. Producer (payment-service) verifica que cumple ese contrato:
   → Ejecuta el pact file contra su propia implementación
   → Falla el build si no lo cumple

3. Pact Broker (servidor central) almacena los contratos y versiones
```

```java
// Consumer: define el contrato
@Pact(consumer = "notification-service", provider = "payment-service")
public RequestResponsePact createPact(PactDslWithProvider builder) {
    return builder
        .given("a payment exists")
        .uponReceiving("a request for payment status")
            .path("/v1/payments/pay_123")
            .method("GET")
        .willRespondWith()
            .status(200)
            .body(new PactDslJsonBody()
                .stringType("paymentId", "pay_123")
                .stringMatcher("status", "PENDING|SETTLED|FAILED", "SETTLED")
                .decimalType("amount", 100.00))
        .toPact();
}
```

**¿Por qué son especialmente útiles en microservicios?**
En un ecosistema con 10+ microservicios, mantener un entorno de integración completo siempre activo es costoso y frágil. Los contract tests permiten detectar incompatibilidades en el momento del build de cada servicio, sin necesidad de desplegar todo el ecosistema.

---

### 27. Coverage suficiente en código financiero

**Mi posición: el número de coverage es una métrica secundaria, no el objetivo.**

```
80% coverage en código financiero puede ser insuficiente.
60% coverage bien diseñado puede ser superior.
```

**Lo que importa más que el número:**

| Qué medir | Por qué |
|---|---|
| **Mutation testing (PIT)** | ¿Los tests realmente detectan bugs? Un test sin asserts da 100% coverage. |
| **Cobertura de ramas** | Más importante que cobertura de líneas en lógica condicional financiera. |
| **Tests de casos límite** | Importes negativos, overflow, divisiones por cero, fechas límite. |
| **Tests de reglas de negocio** | ¿Están testeadas TODAS las reglas del dominio, no solo el happy path? |

```java
// Ejemplo: test que da 100% line coverage pero no detecta un bug
@Test
void calculateInterest() {
    BigDecimal result = interestService.calculate(new LoanRequest(10000, 0.05, 12));
    assertNotNull(result);  // ← ¡Este assert no verifica nada útil!
}

// Test realmente útil con mutation testing en mente:
@Test
void calculateInterest_shouldApplyMonthlyCompounding() {
    BigDecimal result = interestService.calculate(new LoanRequest(10000, 0.05, 12));
    assertThat(result).isEqualByComparingTo(new BigDecimal("10511.62"));  // Valor exacto esperado
}
```

**Mi práctica:**
- > 85% de coverage en capa de dominio (reglas de negocio puras).
- Mutation score > 70% (PIT Maven plugin).
- 100% de cobertura en casos límite documentados por el negocio.
- Tests de propiedad (property-based testing con jqwik) para invariantes financieras.

---

## 🚀 DevOps / Observabilidad

---

### 29. Health checks y métricas para detección temprana de degradación

**Spring Boot Actuator base:**
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health, metrics, prometheus, info
  endpoint:
    health:
      show-details: always
      probes:
        enabled: true   # /actuator/health/liveness y /actuator/health/readiness
```

**Health checks custom:**
```java
@Component
public class KafkaHealthIndicator implements HealthIndicator {

    @Override
    public Health health() {
        try {
            long lag = kafkaConsumerMetrics.getConsumerLag("payment-events");
            if (lag > 10_000) {
                return Health.degraded()
                    .withDetail("consumerLag", lag)
                    .withDetail("message", "Consumer lag is critical")
                    .build();
            }
            return Health.up().withDetail("consumerLag", lag).build();
        } catch (Exception e) {
            return Health.down().withException(e).build();
        }
    }
}
```

**Métricas críticas a exponer (Micrometer → Prometheus → Grafana):**

```java
// Alertas que el equipo de ops debe configurar:

// 1. Tasa de errores de pagos (alerta si > 1%)
Counter.builder("payments.failed")
    .tag("reason", reason)
    .register(meterRegistry);

// 2. Latencia de procesamiento (alerta si p99 > 100ms)
Timer.builder("payment.processing.duration")
    .percentilePrecision(2)
    .publishPercentiles(0.5, 0.95, 0.99)
    .register(meterRegistry);

// 3. Connection pool (alerta si pending > 5)
// HikariCP expone esto automáticamente: hikaricp.connections.pending

// 4. Consumer lag Kafka (alerta si > 5000 mensajes)
// kafka.consumer.fetch.manager.records.lag.max
```

**Dashboard Grafana — paneles imprescindibles:**
- Tasa de requests y errores (RED: Rate, Errors, Duration).
- Latencia p50 / p95 / p99.
- JVM: heap usado, GC pauses, threads activos.
- HikariCP: conexiones activas, en espera, timeout.
- Kafka: consumer lag por topic y grupo.
- Circuit breaker: estado (OPEN/CLOSED/HALF-OPEN).

---

### 28. Distributed Tracing con OpenTelemetry

```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-otel</artifactId>
</dependency>
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-exporter-otlp</artifactId>
</dependency>
```

```yaml
spring:
  application:
    name: payment-service
management:
  tracing:
    sampling:
      probability: 1.0   # 100% en dev; 0.1 en prod
  otlp:
    tracing:
      endpoint: http://tempo:4318/v1/traces
```

```java
// Spring Boot 3 + Micrometer Tracing: instrumentación automática de:
// - HTTP requests (Spring MVC / WebFlux)
// - Kafka producers/consumers
// - JPA queries
// - RestTemplate / WebClient

// Custom span para lógica de negocio crítica:
@Service
public class FraudCheckService {

    private final Tracer tracer;

    public FraudCheckResult check(PaymentRequest req) {
        Span span = tracer.nextSpan().name("fraud-check").start();
        try (Tracer.SpanInScope ws = tracer.withSpan(span)) {
            span.tag("payment.amount", req.getAmount().toString());
            span.tag("payment.currency", req.getCurrency());
            return fraudEngine.evaluate(req);
        } catch (Exception ex) {
            span.error(ex);
            throw ex;
        } finally {
            span.end();
        }
    }
}
```

**Stack de observabilidad completo:**
```
Spring Boot → OpenTelemetry Collector → Tempo (trazas) + Prometheus (métricas) + Loki (logs)
                                              ↓
                                         Grafana (visualización unificada con correlación trace-log-metric)
```

---

### 30. Rollback urgente cuando una release rompe un contrato de API

**Estrategia preventiva (antes del incidente):**

```
1. Contract tests (Pact) en CI → detectar la rotura ANTES del deploy
2. Canary deployment → 5% del tráfico a la nueva versión, observar métricas
3. Feature flags → desactivar la nueva feature sin redesplegar
4. Blue/Green deployment → siempre tener la versión anterior lista
```

**Proceso de rollback urgente (si ya está en producción):**

```bash
# Kubernetes: rollback instantáneo al deployment anterior
kubectl rollout undo deployment/payment-service -n banking

# Verificar estado
kubectl rollout status deployment/payment-service -n banking

# Si el problema está en un cambio de BD (migración incompatible):
# Flyway repair + script de reversión manual (las migraciones NO son reversibles automáticamente)
```

**Protocolo de comunicación durante el incidente:**
```
00:00 → Detectar en Grafana (alerta automática: error rate > 1%)
00:02 → Bridge de incidente abierto (Slack/Teams con equipo on-call)
00:05 → Decisión: rollback o hotfix (depende de la severidad)
00:07 → kubectl rollout undo (si la causa es el nuevo deploy)
00:10 → Verificar métricas vuelven a normal
00:15 → Post-mortem scheduling + notificación a stakeholders
```

**Lección aprendida: versionado como salvaguarda:**
```java
// Mantener /v1 y /v2 en paralelo durante el periodo de transición
// evita que un rollback del producer rompa al consumer
@RequestMapping("/v1/payments")  // Versión estable, siempre disponible
@RequestMapping("/v2/payments")  // Nueva versión, desplegada con canary
```

---

## 🤝 Trabajo en Equipo y Metodología

---

### 31. Documentar una API REST más allá de Swagger/OpenAPI

**Lo que incluyo además del contrato OpenAPI:**

**1. Guía de integración (Integration Guide):**
```markdown
## Autenticación
- Obtener token: POST /auth/token con client_credentials
- Incluir en cada request: Authorization: Bearer <token>
- TTL del token: 15 minutos, renovar con refresh_token

## Idempotencia
- Incluir Idempotency-Key en TODOS los POST y PATCH
- Formato: UUID v4 generado por el cliente
- Si reenví la misma key en < 24h, recibirás la respuesta original cacheada

## Paginación
- Usar cursor-based pagination (no offset) para datasets grandes
- El cursor se devuelve en el header X-Next-Cursor
- Máximo 100 items por página
```

**2. Runbook de errores:**
```markdown
| Código | Significado | Qué hacer |
|--------|-------------|-----------|
| 400 INVALID_IBAN | IBAN con formato incorrecto | Validar con algoritmo Mod-97 antes de enviar |
| 409 DUPLICATE_PAYMENT | Idempotency-Key ya usada con datos diferentes | Generar nueva Idempotency-Key |
| 429 RATE_LIMITED | Superado el límite de requests | Esperar el tiempo indicado en Retry-After header |
| 503 SERVICE_UNAVAILABLE | Mantenimiento programado | Consultar calendar en developer.bank.com/status |
```

**3. Colección Postman / Bruno** — con entornos (dev, pre, prod) y ejemplos reales.

**4. Changelog versionado** — qué cambió entre v1 y v2, qué está deprecated y cuándo se retira.

**5. SLA y límites:**
```markdown
- Rate limit: 1000 req/min por cliente
- Latencia garantizada: p99 < 200ms (en condiciones normales)
- Disponibilidad: 99.95% (excluyendo mantenimientos programados)
- Ventana de mantenimiento: domingos 02:00-04:00 UTC
```

---

### 32. Desacuerdo técnico con un compañero — cómo lo resolví

**Situación real:**

En el desarrollo del sistema de notificaciones, tuve un desacuerdo con un compañero sobre si usar **REST síncrono** o **Kafka asíncrono** para comunicar el `order-service` con el `notification-service`.

Mi compañero prefería REST porque "es más simple y ya tenemos el cliente Feign configurado".

Yo defendía Kafka porque el `notification-service` no debería ser un punto de fallo del flujo de compra.

**Cómo lo resolví:**

1. **Evité el debate de opiniones** y llevé datos concretos: ¿qué pasa si `notification-service` está caído? Con REST, el pedido también falla. Con Kafka, el pedido se crea y la notificación se reintenta.

2. **Propuse un spike técnico corto** (2 horas) para implementar ambas soluciones en una rama y medir la diferencia en complejidad y resiliencia.

3. **Usamos el Architecture Decision Record (ADR)** para documentar la decisión con sus trade-offs, de forma que el equipo y futuros miembros entendieran el razonamiento.

4. **Resultado:** acordamos Kafka. Mi compañero reconoció que la resiliencia era prioritaria para este caso. Yo reconocí que su preocupación sobre la complejidad era válida y propuse encapsularla en un módulo compartido.

> La clave fue separar el ego del debate técnico y orientar la conversación a criterios objetivos: resiliencia, SLA, impacto en el cliente.

---

### 33. Priorizar deuda técnica frente a nuevas funcionalidades

**Mi enfoque: hacer la deuda técnica visible y cuantificable**

El error más común es tratar la deuda técnica como algo "interno" que el PO no puede ver. Mi estrategia:

**1. Traducir deuda técnica a impacto de negocio:**

```
❌ "Necesitamos refactorizar el módulo de pagos" (el PO no entiende el valor)

✅ "El módulo de pagos tiene una deuda técnica que nos hace tardar 
   3 días en implementar cada nueva forma de pago. Si lo refactorizamos 
   (2 semanas), las siguientes 5 features de pagos tardarán 1 día cada una 
   → recuperamos la inversión en 2 meses"
```

**2. Incluir deuda técnica en el Definition of Done:**
```markdown
# Definition of Done
- [ ] Tests unitarios con > 80% coverage en dominio
- [ ] Sin deuda técnica nueva introducida (SonarQube Quality Gate: passed)
- [ ] Si se introduce deuda técnica justificada → ticket creado y estimado
```

**3. Regla del Boy Scout integrada en el proceso:**
```
Cada PR puede incluir hasta 20% de tiempo de refactoring 
del código que toca, sin necesidad de ticket separado.
```

**4. Deuda técnica como riesgo en el roadmap:**

Cuando la deuda técnica afecta a la estabilidad o seguridad del sistema (especialmente crítico en banca), la convierto en un **riesgo de negocio** con probabilidad e impacto cuantificado. En banca, un incidente de seguridad o un downtime tiene coste regulatorio real (sanciones del Banco de España, PCI DSS). Eso sí hace que el PO la priorice.

**5. Nunca acumular silenciosamente:**
Si el PO decide no priorizar la deuda técnica después de tener la información, lo acepto y lo documento. Pero nunca la escondo ni la "hago de noche" sin visibilidad del equipo.

---

*Documento generado para preparación de entrevista técnica — Banca Corporativa Backend*
*Proyecto de referencia: demo (order-service / inventory-service / notification-service)*

---

---

# 🎯 PREGUNTAS DE SITUACIÓN — "¿Qué pasaría si...?"

> Este tipo de preguntas son las favoritas de los managers técnicos senior. No buscan que recites teoría — buscan que **razones en voz alta** sobre un sistema real que falla. La respuesta correcta siempre tiene esta estructura: **qué pasa → por qué pasa → cómo lo detectas → cómo lo resuelves → cómo lo evitas en el futuro.**

---

## 🔴 ESCENARIO 1 — El microservicio B no responde

**Pregunta:** *"El microservicio A llama por REST al microservicio B para validar el stock antes de crear un pedido. El microservicio B no responde. ¿Qué pasa?"*

---

### ❌ Si el código está MAL implementado

```
order-service llama a inventory-service
        │
        │  RestTemplate sin timeout configurado
        │
        ▼
inventory-service no responde (está caído o muy lento)
        │
        │  El hilo de order-service se queda bloqueado ESPERANDO
        │  ...1 segundo... ...10 segundos... ...30 segundos...
        │
        ▼
Llegan más requests al order-service
        │
        │  Cada request bloquea un hilo esperando a inventory-service
        │  200 requests = 200 hilos bloqueados
        │
        ▼
Pool de hilos de Tomcat AGOTADO
        │
        ▼
order-service también se cae ← aunque él no tenía ningún problema
        │
        ▼
El API Gateway empieza a dar 503 a los usuarios
EFECTO DOMINÓ: un servicio caído tumba todo el sistema
```

### ✅ Si el código está BIEN implementado

```
order-service llama a inventory-service
        │
        │  Feign client con timeout de 2s + Resilience4j
        │
        ▼
inventory-service no responde después de 2s
        │
        │  TimeLimiter lanza TimeoutException
        │  El hilo se LIBERA inmediatamente (no sigue esperando)
        │
        ▼
Circuit Breaker registra el fallo
        │
        │  Si supera el 50% de fallos → circuito se ABRE
        │
        ▼
Siguientes requests → fallback INMEDIATO (sin llamar a inventory-service)
        │
        │  Opciones de fallback:
        │  A) Aprobar el pedido con verificación de stock diferida
        │  B) Devolver error controlado al cliente: "Servicio temporalmente no disponible"
        │  C) Usar caché local con el último dato de stock conocido
        │
        ▼
order-service sigue funcionando para el resto de operaciones
inventory-service puede recuperarse sin presión adicional
```

**El código que hace que funcione bien:**

```java
// Feign client con timeout
@FeignClient(
    name = "inventory-service",
    configuration = InventoryClientConfig.class
)
public interface InventoryClient {

    @GetMapping("/v1/stock/{itemId}")
    StockResponse checkStock(@PathVariable String itemId);
}

@Configuration
public class InventoryClientConfig {

    @Bean
    public Request.Options requestOptions() {
        return new Request.Options(
            1, TimeUnit.SECONDS,   // connectTimeout: 1s para conectar
            2, TimeUnit.SECONDS,   // readTimeout: 2s para recibir respuesta
            true
        );
    }
}

// Circuit Breaker + fallback
@Service
public class StockVerificationService {

    @CircuitBreaker(name = "inventoryService", fallbackMethod = "fallbackStock")
    @TimeLimiter(name = "inventoryService")
    public CompletableFuture<StockResponse> checkStock(String itemId) {
        return CompletableFuture.supplyAsync(() -> inventoryClient.checkStock(itemId));
    }

    // Se ejecuta cuando el circuito está abierto o hay timeout
    public CompletableFuture<StockResponse> fallbackStock(String itemId, Exception ex) {
        log.warn("Inventory service unavailable for item {}, using fallback. Cause: {}",
            itemId, ex.getMessage());

        // Opción: aprobar con reserva optimista y compensar si no hay stock real
        return CompletableFuture.completedFuture(
            StockResponse.optimisticallyApproved(itemId)
        );
    }
}
```

**¿Qué decir en la entrevista?**
> *"Si el código está bien, el Circuit Breaker de Resilience4j detecta que inventory-service no responde, libera el hilo inmediatamente gracias al TimeLimiter, y ejecuta el fallback. El circuito se abre después de N fallos consecutivos, así que las siguientes llamadas ni siquiera intentan contactar a inventory-service — devuelven el fallback instantáneamente. order-service sigue vivo y funcionando. inventory-service puede recuperarse sin recibir más carga. Cuando se recupera, el circuito pasa a HALF-OPEN, deja pasar unas pocas peticiones de prueba, y si funcionan vuelve a CLOSED."*

---

## 🔴 ESCENARIO 2 — El mensaje llega a Kafka pero el consumidor falla al procesarlo

**Pregunta:** *"El order-service publica un evento OrderCreated en Kafka. El inventory-service lo consume, pero falla al actualizar el stock en base de datos. ¿Qué pasa?"*

---

### ❌ Si está MAL implementado

```
inventory-service consume el mensaje de Kafka
        │
        │  Intenta actualizar BD → falla (timeout de BD)
        │  Lanza excepción → el listener de Kafka captura el error
        │
        ▼
Sin manejo de error configurado:
        │
        │  Opción A: ignora el error y hace commit del offset
        │            → el mensaje SE PIERDE para siempre
        │            → el stock nunca se actualiza 💸
        │
        │  Opción B: no hace commit y reintenta infinitamente
        │            → bloquea TODA la partición de Kafka
        │            → ningún otro mensaje de esa partición se procesa
        │            → el sistema se atasca
```

### ✅ Si está BIEN implementado

```
inventory-service consume el mensaje de Kafka
        │
        │  Intenta actualizar BD → falla
        │
        ▼
DefaultErrorHandler con ExponentialBackOff:
        │
        │  Reintento 1 → espera 1s → falla
        │  Reintento 2 → espera 2s → falla
        │  Reintento 3 → espera 4s → falla
        │  Reintento 4 → espera 8s → falla
        │
        ▼
Se agotan los reintentos → DeadLetterPublishingRecoverer
        │
        │  El mensaje va a: "order-events.DLT"
        │  El offset SE COMMITEA → los demás mensajes siguen fluyendo
        │
        ▼
Consumer del DLT:
        │  Guarda en tabla FAILED_EVENTS
        │  Alerta en PagerDuty al equipo on-call
        │  UI de backoffice para reprocesar manualmente cuando se resuelva la BD
```

```java
// El handler que hace que todo esto ocurra automáticamente
@Bean
public DefaultErrorHandler errorHandler(KafkaTemplate<String, Object> kafkaTemplate) {
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);

    ExponentialBackOffWithMaxRetries backoff = new ExponentialBackOffWithMaxRetries(4);
    backoff.setInitialInterval(1_000L);
    backoff.setMultiplier(2.0);

    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backoff);

    // Errores de BD → reintentables (puede ser transitorio)
    // Errores de negocio → NO reintentables (el reintento no arregla nada)
    handler.addNotRetryableExceptions(
        InvalidOrderException.class,
        ItemNotFoundException.class
    );

    return handler;
}
```

---

## 🔴 ESCENARIO 3 — El usuario paga y el pod muere a mitad del proceso

**Pregunta:** *"El payment-service recibe un pago, lo guarda en base de datos, y justo antes de publicar el evento en Kafka el pod de Kubernetes se reinicia. ¿Qué pasa con ese pago?"*

---

### ❌ Si está MAL implementado

```java
// Publicación directa SIN Outbox Pattern
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);          // ✅ Guardado en BD
    // ← POD MUERE AQUÍ
    kafkaTemplate.send("payments", event); // ❌ NUNCA SE EJECUTA
}
```

```
Resultado:
  BD: pago guardado con estado PENDING ✅
  Kafka: ningún evento publicado ❌
  settlement-service: no sabe que existe este pago → nunca lo liquida
  notification-service: no sabe → el cliente nunca recibe confirmación
  El dinero está "congelado" en PENDING para siempre
  → Inconsistencia total en el sistema
```

### ✅ Si está BIEN implementado con Outbox Pattern

```java
@Transactional
public void processPayment(PaymentCommand cmd) {
    paymentRepo.save(payment);
    outboxRepo.save(new OutboxEvent("PaymentProcessed", payment.getId(), jsonPayload));
    // COMMIT atómico: ambos registros se guardan juntos O ninguno
    // ← POD MUERE AQUÍ → la transacción hace rollback de los DOS
    // ← O ya había hecho COMMIT → Debezium publicará el evento cuando arranque
}
```

```
Caso A: El pod muere ANTES del COMMIT
  BD: rollback de todo → ni el pago ni el outbox existen
  El cliente recibirá un error → puede reintentar (con Idempotency-Key)
  Sistema consistente ✅

Caso B: El pod muere DESPUÉS del COMMIT
  BD: pago + evento outbox guardados ✅
  Debezium: cuando detecta el INSERT en outbox → publica en Kafka
  settlement-service: recibe el evento y liquida el pago ✅
  Sistema consistente ✅

En ningún caso hay un pago "fantasma" sin evento.
```

---

## 🔴 ESCENARIO 4 — Dos instancias del mismo servicio procesan el mismo mensaje de Kafka

**Pregunta:** *"Tienes 3 pods del inventory-service consumiendo del mismo topic de Kafka. ¿Puede un mismo mensaje ser procesado por dos pods a la vez?"*

---

### La respuesta

```
Topic: order-events (6 particiones)
Consumer group: inventory-service-group

Pod 1 → asignado particiones 0, 1
Pod 2 → asignado particiones 2, 3
Pod 3 → asignado particiones 4, 5

Kafka garantiza que dentro de un mismo consumer group,
cada partición es consumida por UN SOLO consumidor a la vez.

→ El mismo mensaje NO puede ser procesado por dos pods simultáneamente
   en condiciones normales.
```

**Pero sí puede ocurrir en estos casos:**

```
CASO 1 — Rebalance durante el procesamiento:
  Pod 1 consume mensaje de partición 0
  Pod 1 tarda mucho (BD lenta) → max.poll.interval.ms expira
  Kafka cree que Pod 1 está muerto → rebalance
  Partición 0 se reasigna a Pod 2
  Pod 2 empieza a procesar desde el último offset commiteado
  Pod 1 termina y también commitea
  → MISMO MENSAJE PROCESADO DOS VECES

CASO 2 — Pod muere después de procesar pero antes de commitear offset:
  Pod 1 procesa el mensaje ✅ (actualiza BD)
  Pod 1 muere antes de commitear el offset ❌
  Kafka reenvía el mensaje al Pod 2
  → MISMO MENSAJE PROCESADO DOS VECES
```

**¿Cómo lo resuelves?**

```java
// La guard de idempotencia en el consumidor lo resuelve:
@KafkaListener(topics = "order-events", groupId = "inventory-service-group")
@Transactional
public void consume(OrderCreatedEvent event) {
    String eventId = event.getEventId();

    // INSERT con PK — si ya existe, DataIntegrityViolationException
    try {
        processedEventsRepo.insert(new ProcessedEvent(eventId, Instant.now()));
    } catch (DataIntegrityViolationException e) {
        log.warn("Duplicate event ignored: {}", eventId);
        return;  // El segundo pod ignora el mensaje silenciosamente
    }

    // Solo llega aquí el PRIMER pod que procese este eventId
    inventoryService.decreaseStock(event.getItemId(), event.getQuantity());
}
```

```yaml
# También ajustar estos parámetros para reducir la probabilidad:
spring:
  kafka:
    consumer:
      max-poll-interval-ms: 300000   # 5 min — tiempo máximo entre polls
      max-poll-records: 10           # Procesar de 10 en 10, no de 500 en 500
                                     # Reduce el tiempo por batch → menos riesgo de timeout
```

---

## 🔴 ESCENARIO 5 — La base de datos se cae durante una transferencia bancaria

**Pregunta:** *"Un cliente está haciendo una transferencia. El payment-service debita la cuenta origen correctamente, pero justo al intentar abonar en la cuenta destino la base de datos devuelve un error. ¿Qué pasa con el dinero?"*

---

### ❌ Si está MAL implementado (sin Saga)

```
payment-service:
  1. Debita cuenta origen: -1000€  ✅ COMMIT en BD
  2. Abona cuenta destino: +1000€  ❌ ERROR de BD

Resultado:
  Cuenta origen: -1000€ (el dinero se fue)
  Cuenta destino: +0€   (el dinero no llegó)
  1000€ han DESAPARECIDO del sistema ← catástrofe regulatoria
```

### ✅ Si está BIEN implementado con Saga + transacciones compensatorias

```
Saga Orchestrator gestiona la transferencia:

Paso 1: DebitSourceAccount (-1000€ de cuenta origen)
        → OK ✅ → continúa

Paso 2: CreditTargetAccount (+1000€ en cuenta destino)
        → ERROR ❌ → la Saga detecta el fallo

COMPENSACIÓN AUTOMÁTICA:
Paso 2C: RefundSourceAccount (+1000€ devueltos a cuenta origen)
         → La Saga ejecuta la transacción inversa del paso 1

Resultado final:
  Cuenta origen: saldo intacto ✅
  Cuenta destino: sin cambios ✅
  El cliente recibe: "Transferencia fallida, su saldo no ha sido modificado"
```

```java
@SagaOrchestrator
public class TransferSaga {

    @StartSaga
    @SagaEventHandler(associationProperty = "transferId")
    public void on(TransferInitiatedEvent event) {
        // Paso 1: pedir débito
        commandGateway.send(new DebitSourceAccountCommand(
            event.getSourceAccountId(),
            event.getAmount(),
            event.getTransferId()
        ));
    }

    @SagaEventHandler(associationProperty = "transferId")
    public void on(SourceAccountDebitedEvent event) {
        // Paso 1 OK → pedir crédito
        commandGateway.send(new CreditTargetAccountCommand(
            event.getTargetAccountId(),
            event.getAmount(),
            event.getTransferId()
        ));
    }

    @SagaEventHandler(associationProperty = "transferId")
    public void on(TargetAccountCreditFailedEvent event) {
        // Paso 2 falló → compensar el paso 1 (devolver el dinero)
        commandGateway.send(new RefundSourceAccountCommand(
            event.getSourceAccountId(),
            event.getAmount(),
            event.getTransferId()
        ));
    }

    @SagaEventHandler(associationProperty = "transferId")
    public void on(SourceAccountRefundedEvent event) {
        // Compensación completada → notificar al cliente del fallo
        commandGateway.send(new NotifyTransferFailedCommand(event.getTransferId()));
        SagaLifecycle.end();  // La saga termina
    }

    @SagaEventHandler(associationProperty = "transferId")
    public void on(TargetAccountCreditedEvent event) {
        // Todo OK → notificar éxito
        commandGateway.send(new NotifyTransferSuccessCommand(event.getTransferId()));
        SagaLifecycle.end();
    }
}
```

---

## 🔴 ESCENARIO 6 — El sistema recibe 10x el tráfico habitual de golpe

**Pregunta:** *"Es el día del Black Friday. A las 00:00 llegan 50.000 peticiones por segundo en lugar de las 5.000 habituales. ¿Qué pasa en tu sistema?"*

---

### ❌ Sin diseño para escala

```
50.000 TPS llegan al payment-service (10 pods)
        │
        │  Cada pod recibe 5.000 TPS
        │  HikariCP pool: 50 conexiones × 10 pods = 500 conexiones a Oracle
        │  Oracle admite máximo 300 conexiones concurrentes
        │
        ▼
Oracle saturado → timeout de conexiones → HikariCP agotado
        │
        ▼
payment-service devuelve 500 a todos los clientes
Sistema caído en producción en el día más importante del año
```

### ✅ Con diseño defensivo

```
50.000 TPS llegan al API Gateway
        │
        │  Rate limiting: máximo 10.000 TPS por cliente
        │  El exceso recibe 429 Too Many Requests con Retry-After header
        │
        ▼
10.000 TPS llegan al payment-service
        │
        │  Kubernetes HPA detecta CPU > 70% → escala de 10 a 30 pods
        │  (tarda ~60s en arrancar los nuevos pods)
        │
        ▼
Durante esos 60s: Kafka actúa como buffer
        │
        │  Las peticiones que no puede atender inmediatamente
        │  se encolan en Kafka (soporta millones de mensajes)
        │
        ▼
30 pods procesan la cola de Kafka progresivamente
        │
        │  Bulkhead limita llamadas a Oracle: máximo 15 conexiones por pod
        │  = 450 conexiones totales → Oracle puede aguantar
        │
        ▼
El sistema se degrada de forma CONTROLADA:
  → Algunos pagos tardan 30s en lugar de 2s (pero se procesan)
  → Ningún pago se pierde (están en Kafka)
  → Ningún servicio se cae
```

**Las configuraciones que lo hacen posible:**

```yaml
# API Gateway — Rate limiting
spring:
  cloud:
    gateway:
      routes:
        - id: payment-service
          filters:
            - name: RequestRateLimiter
              args:
                redis-rate-limiter.replenishRate: 10000   # tokens/segundo
                redis-rate-limiter.burstCapacity: 15000   # pico máximo

---
# Kubernetes — Autoescalado
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata:
  name: payment-service-hpa
spec:
  scaleTargetRef:
    name: payment-service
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

## 🔴 ESCENARIO 7 — Detectas que un mensaje XML de SEPA está llegando con datos incorrectos

**Pregunta:** *"Llevan 2 horas llegando mensajes pain.001 de un cliente corporativo. De repente ves en los logs que los últimos 50 mensajes han fallado la validación XSD. ¿Qué haces?"*

---

### El proceso de diagnóstico y respuesta

```
PASO 1 — Detectar (debería ser automático, no manual)
  Alerta en Grafana: validation_errors_total > umbral
  Dashboard muestra: 50 mensajes rechazados en la última hora
  Logs muestran: "ERROR line 23: Value 'EUR2' is not valid for Ccy attribute"

PASO 2 — Contener el daño
  Los mensajes ya rechazados están en la tabla FAILED_VALIDATIONS
  → No han entrado al sistema → no hay datos corruptos en BD ✅
  → No se han publicado en Kafka → los servicios downstream no se han visto afectados ✅
  → El diseño "validar primero" te ha protegido

PASO 3 — Identificar la causa raíz
  Comparar un mensaje que funcionaba ayer vs uno que falla hoy
  El cliente cambió su ERP de SAP 4.6 a SAP S/4HANA
  El nuevo SAP genera "EUR2" en lugar de "EUR" como código de moneda
  → Breaking change en el generador del cliente sin avisar

PASO 4 — Solución a corto plazo
  Opción A: pedir al cliente que corrija su ERP y reenvíe los ficheros
  Opción B: añadir normalización en tu capa de integración (transformar "EUR2" → "EUR")
            → SOLO si es un error conocido y tienes certeza del mapeo correcto
            → En banca, normalizas con cautela: un mapeo incorrecto = dinero mal enviado

PASO 5 — Reprocesar los mensajes fallidos (cuando se resuelva)
  Los 50 mensajes están guardados en FAILED_VALIDATIONS
  Una vez corregido el problema, los reprocesas desde backoffice
  → Nadie pierde ningún pago
```

```java
// El log que te da toda la información necesaria
public ValidationResult validate(String xmlMessage, String clientId, String fileName) {
    ValidationResult result = xsdValidator.validate(xmlMessage, "pain.001");

    if (!result.isValid()) {
        // Guarda el mensaje original + todos los errores para reprocesar después
        failedValidationRepo.save(FailedValidation.builder()
            .clientId(clientId)
            .fileName(fileName)
            .rawXml(xmlMessage)              // el XML original sin tocar
            .errors(result.getErrors())      // lista de todos los errores XSD
            .receivedAt(Instant.now())
            .status(FailedValidationStatus.PENDING_REPROCESS)
            .build()
        );

        // Métrica para la alerta de Grafana
        meterRegistry.counter("xml.validation.errors",
            "client", clientId,
            "messageType", "pain.001"
        ).increment();
    }

    return result;
}
```

---

## 🔴 ESCENARIO 8 — Haces un deploy en producción y empieza a dar errores

**Pregunta:** *"Acabas de desplegar la versión 2.1.0 del payment-service. A los 5 minutos las alertas de Grafana saltan: el error rate sube del 0.1% al 15%. ¿Qué haces?"*

---

### El protocolo real paso a paso

```
00:00 → Deploy completado de v2.1.0
00:05 → Alerta: error_rate > 5% (threshold configurado en Grafana)
00:06 → Miras el dashboard:
          - Latencia p99: 2000ms (antes era 80ms) ← algo va muy mal
          - Errores: NullPointerException en PaymentMapper.java:47
          - Solo afecta a pagos con currency = "USD" (no a "EUR")
00:07 → DECISIÓN: ¿rollback o hotfix?
          - El bug afecta al 20% de los pagos (los de USD)
          - Hotfix tardaría 30 min mínimo en pasar CI/CD
          - Rollback tarda 30 segundos
          → ROLLBACK inmediato

00:07 → kubectl rollout undo deployment/payment-service -n banking
00:08 → kubectl rollout status deployment/payment-service -n banking
          "deployment successfully rolled out" ← v2.0.9 activa
00:09 → Grafana: error rate vuelve a 0.1% ✅
00:10 → Comunicar en el canal de incidentes:
          "Rollback completado. Sistema estable. Investigando causa raíz."

DESPUÉS:
  Reproducir el bug en local con un test:
    @Test
    void shouldHandleUsdPayments() { ... }  ← este test no existía → lo añadimos
  Fix + test verde → PR → code review → nuevo deploy con canary (5% del tráfico)
  Post-mortem: ¿por qué el test no lo cubría? ¿qué proceso falla?
```

**La configuración de K8s que hace el rollback instantáneo posible:**

```yaml
# El deployment guarda el historial de versiones anteriores
apiVersion: apps/v1
kind: Deployment
spec:
  revisionHistoryLimit: 5      # Guarda las últimas 5 versiones → rollback instantáneo
  strategy:
    type: RollingUpdate
    rollingUpdate:
      maxSurge: 1              # Levanta 1 pod nuevo antes de matar el viejo
      maxUnavailable: 0        # Nunca baja la capacidad durante el deploy → zero downtime
```

```bash
# Comandos de rollback
kubectl rollout undo deployment/payment-service          # Vuelve a la versión anterior
kubectl rollout undo deployment/payment-service --to-revision=3  # Vuelve a una versión específica
kubectl rollout history deployment/payment-service       # Ver historial de versiones
```

---

## 🔴 ESCENARIO 9 — Dos usuarios intentan comprar el último artículo en stock al mismo tiempo

**Pregunta:** *"Solo queda 1 unidad de un producto. Dos usuarios pulsan 'Comprar' al mismo tiempo. ¿Qué pasa? ¿Pueden comprar los dos?"*

---

### ❌ Sin control de concurrencia

```java
// El código peligroso:
public void decreaseStock(String itemId, int quantity) {
    Item item = itemRepo.findById(itemId).get();
    // Thread A lee: stock = 1
    // Thread B lee: stock = 1  ← los dos leen el mismo valor
    if (item.getStock() >= quantity) {
        item.setStock(item.getStock() - quantity);  // A: 1-1=0, B: 1-1=0
        itemRepo.save(item);  // Los dos guardan stock = 0
    }
    // Resultado: dos pedidos confirmados con stock = 0
    // Se han vendido 2 unidades cuando solo había 1 ← overselling
}
```

### ✅ Con Optimistic Locking (mejor para baja contención)

```java
@Entity
public class Item {
    @Id
    private String id;
    private int stock;

    @Version                    // ← JPA añade una columna "version" en BD
    private Long version;       // Se incrementa en cada UPDATE
}

public void decreaseStock(String itemId, int quantity) {
    Item item = itemRepo.findById(itemId).get();
    // Thread A: item.version = 5, stock = 1
    // Thread B: item.version = 5, stock = 1

    if (item.getStock() < quantity) throw new InsufficientStockException();

    item.setStock(item.getStock() - quantity);
    itemRepo.save(item);
    // JPA genera: UPDATE items SET stock=0, version=6 WHERE id=? AND version=5
    // Thread A ejecuta primero → versión cambia a 6 ✅
    // Thread B intenta: WHERE version=5 → ya no existe → 0 filas afectadas
    // JPA lanza: OptimisticLockException → Thread B recibe error controlado
}

// En el controller:
catch (OptimisticLockException e) {
    // El segundo usuario recibe: "Lo sentimos, el artículo ya no está disponible"
    throw new StockUnavailableException("Item sold out");
}
```

### ✅ Con Pessimistic Locking (mejor para alta contención)

```java
public interface ItemRepository extends JpaRepository<Item, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)  // SELECT ... FOR UPDATE
    @Query("SELECT i FROM Item i WHERE i.id = :id")
    Optional<Item> findByIdWithLock(@Param("id") String id);
}

@Transactional
public void decreaseStock(String itemId, int quantity) {
    // Thread A adquiere el lock → Thread B espera aquí bloqueado
    Item item = itemRepo.findByIdWithLock(itemId)
        .orElseThrow(() -> new ItemNotFoundException(itemId));

    // Thread A: comprueba stock=1, descuenta → commit → libera lock
    // Thread B: ahora puede leer → stock=0 → InsufficientStockException
    if (item.getStock() < quantity) throw new InsufficientStockException();

    item.setStock(item.getStock() - quantity);
    itemRepo.save(item);
}
```

**¿Cuándo usar cada uno?**
```
Optimistic Locking  → cuando los conflictos son RAROS (la mayoría de casos)
                      el usuario ve el error solo si hay colisión real
                      no bloquea la BD mientras procesa
                      mejor para escalabilidad

Pessimistic Locking → cuando los conflictos son FRECUENTES (flash sales, subastas)
                      garantía total de que no hay overselling
                      puede generar cuellos de botella en alta concurrencia
```

---

## 🔴 ESCENARIO 10 — El token JWT de un usuario expira en mitad de una operación

**Pregunta:** *"Un usuario está haciendo una transferencia bancaria larga. Su JWT expira justo cuando el payment-service intenta llamar al account-service para hacer el débito. ¿Qué pasa?"*

---

### ❌ Sin manejo → el pago queda a medias

```
Usuario inicia transferencia → JWT válido ✅
payment-service procesa parte de la lógica
payment-service llama a account-service con el JWT
        │
        │  JWT expirado durante el procesamiento
        ▼
account-service devuelve 401 Unauthorized
payment-service no sabe qué hacer → propaga el error al usuario
Resultado: la transferencia queda incompleta, estado inconsistente
```

### ✅ Separando autenticación del usuario de la comunicación interna

```
El JWT del usuario solo se usa en el API Gateway (borde del sistema).
La comunicación INTERNA entre microservicios usa tokens de servicio (mTLS o service tokens).

API Gateway valida el JWT → si es válido, extrae el userId y lo propaga en headers internos
Los microservicios internos se comunican con sus propios tokens de corta vida (OAuth2 client_credentials)
Si el JWT del usuario expira DESPUÉS de que el API Gateway lo validó → no afecta al procesamiento interno

```

```java
// API Gateway: valida el JWT del usuario y propaga claims como headers internos
@Component
public class AuthenticationGatewayFilter implements GlobalFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String jwt = extractBearer(exchange.getRequest());
        JwtClaims claims = jwtValidator.validate(jwt);  // Valida aquí, una sola vez

        // Propaga el userId como header interno (no el JWT completo)
        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
            .header("X-User-Id", claims.getUserId())
            .header("X-User-Roles", String.join(",", claims.getRoles()))
            .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }
}

// Los microservicios internos confían en el header X-User-Id (ya validado por el gateway)
// Se comunican entre sí con tokens de servicio (client_credentials), no con el JWT del usuario
@FeignClient(name = "account-service", configuration = ServiceTokenConfig.class)
public interface AccountClient {
    @PostMapping("/v1/accounts/{id}/debit")
    void debit(@PathVariable String id, @RequestBody DebitRequest req);
}

@Configuration
public class ServiceTokenConfig {
    @Bean
    public RequestInterceptor serviceTokenInterceptor(OAuth2AuthorizedClientManager manager) {
        // Obtiene un token de servicio (client_credentials) propio del payment-service
        // Este token tiene su propio ciclo de vida, independiente del JWT del usuario
        return template -> {
            OAuth2AccessToken token = manager
                .authorize(OAuth2AuthorizeRequest
                    .withClientRegistrationId("payment-service")
                    .principal("payment-service")
                    .build())
                .getAccessToken();
            template.header("Authorization", "Bearer " + token.getTokenValue());
        };
    }
}
```

---

## 📋 Resumen — Cómo responder cualquier escenario en la entrevista

**La estructura que siempre funciona:**

```
1. "Si el código está mal, lo que pasaría es..."
        → describe el problema concreto (efecto dominó, datos perdidos, etc.)

2. "Si el código está bien, el sistema lo maneja así..."
        → Circuit Breaker, DLT, Saga, Idempotencia, Outbox...

3. "Lo detectaríamos con..."
        → métricas en Grafana, alertas, logs estructurados, tracing

4. "Para evitarlo en el futuro..."
        → test que cubra ese caso, mejora de configuración, post-mortem
```

> 💡 **El objetivo del entrevistador** no es que sepas la respuesta perfecta de memoria. Es ver que **piensas en sistemas**, que entiendes los fallos en cascada, y que sabes que en producción todo puede fallar — y que tu código está diseñado para eso.


