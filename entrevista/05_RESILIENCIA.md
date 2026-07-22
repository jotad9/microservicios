# ⚡ Patrones de Resiliencia con Spring Boot

> [← Volver al índice](./README.md)

---

## La idea central

> Todos estos patrones tienen el mismo objetivo: **fallar rápido y de forma controlada**, en lugar de fallar lento y en cascada. En banca, un servicio externo caído no puede tumbar todo el sistema.

**Dependencia:**
```xml
<dependency>
    <groupId>io.github.resilience4j</groupId>
    <artifactId>resilience4j-spring-boot3</artifactId>
</dependency>
```

---

## 🔌 Circuit Breaker — el más importante

### El problema sin Circuit Breaker:

```
Banco externo caído → request espera 30s → timeout ❌
200 requests simultáneos → 200 hilos bloqueados 30s
→ Pool de Tomcat agotado
→ TU servicio también se cae aunque no es el que falla
→ EFECTO DOMINÓ: todo el sistema cae por un servicio externo
```

### Los 3 estados:

```
         Demasiados fallos (50%)
CLOSED ──────────────────────────→ OPEN
(normal, deja pasar)               (cortocircuito → fallback inmediato)
    ↑                                     │
    │   Prueba exitosa                     │ Espera waitDuration (30s)
    │                                     ▼
    └───────────────────────── HALF-OPEN
                               (deja pasar 3 peticiones de prueba)
                               Si funcionan → CLOSED ✅
                               Si fallan    → OPEN de nuevo
```

### Implementación:

```java
@Service
public class PaymentGatewayService {

    @CircuitBreaker(name = "paymentGateway", fallbackMethod = "fallbackPayment")
    public PaymentResponse sendToBank(PaymentRequest request) {
        return externalBankClient.process(request);
    }

    // Spring lo llama cuando el circuito está OPEN o cuando falla
    public PaymentResponse fallbackPayment(PaymentRequest request, Exception ex) {
        log.warn("Circuit open for payment {}: {}", request.getId(), ex.getMessage());
        pendingPaymentsQueue.add(request);
        return PaymentResponse.queued(request.getId(), "Processing delayed");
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
        permittedNumberOfCallsInHalfOpenState: 3
        slowCallRateThreshold: 80           # También abre si el 80% tardan más de...
        slowCallDurationThreshold: 5s       # ...5 segundos (LENTITUD también es fallo)
```

---

## 🔄 Retry — reintentar con inteligencia

### ⚠️ No todo se debe reintentar:

```
✅ Reintentar:              ❌ NO reintentar:
  - Timeout de red            - 400 Bad Request
  - 503 Service Down          - 401 Unauthorized
  - Conexión rechazada        - InsufficientFundsException
  - BD saturada               - 404 Not Found
```

### Implementación:

```java
@Retry(name = "databaseRetry", fallbackMethod = "fallbackSave")
public void saveTransaction(Transaction tx) {
    transactionRepository.save(tx);
}

public void fallbackSave(Transaction tx, Exception ex) {
    recoveryQueue.add(tx);
    alertingService.alert("Transaction could not be saved after retries", tx.getId());
}
```

```yaml
resilience4j:
  retry:
    instances:
      databaseRetry:
        maxAttempts: 3
        waitDuration: 500ms
        enableExponentialBackoff: true
        exponentialBackoffMultiplier: 2     # 500ms → 1000ms → 2000ms
        randomizedWaitFactor: 0.2           # ±20% aleatorio → evita que 1000 pods reintenten exactamente a la vez
        retryExceptions:
          - org.springframework.dao.TransientDataAccessException
          - java.net.ConnectException
        ignoreExceptions:
          - com.bank.exception.InsufficientFundsException
          - com.bank.exception.InvalidIbanException
```

**¿Por qué backoff exponencial y no fijo?**
Si 1000 instancias reintentan al mismo tiempo con intervalo fijo, generan un pico de carga que puede tumbar el servicio que intenta recuperarse. El backoff exponencial + jitter aleatorio dispersa los reintentos en el tiempo.

---

## 🚧 Bulkhead — compartimentar el barco

### El problema:

```
SIN Bulkhead:
  Thread pool: 200 hilos en total
  Banco externo lento → acumula 200 llamadas esperando → 200 hilos ocupados
  → Una consulta de saldo (rápida) no puede procesarse → SIN HILOS LIBRES
  → Todo el servicio degradado por UN servicio externo

CON Bulkhead:
  Banco externo → máximo 10 hilos
  Consulta saldo → máximo 50 hilos
  → El banco externo llena sus 10 → el resto sigue funcionando
```

**Analogía:** Los barcos tienen compartimentos estancos. Si uno se inunda, los demás no se ven afectados.

```java
@Bulkhead(name = "externalBank", fallbackMethod = "fallbackBank")
public BankResponse callExternalBank(String iban) {
    return externalBankClient.query(iban);
}

public BankResponse fallbackBank(String iban, BulkheadFullException ex) {
    return BankResponse.degraded("Service at capacity, try again shortly");
}
```

```yaml
resilience4j:
  bulkhead:
    instances:
      externalBank:
        maxConcurrentCalls: 10      # Máximo 10 llamadas simultáneas
        maxWaitDuration: 100ms      # Si los 10 ocupados, espera max 100ms antes de rechazar
```

---

## ⏱️ TimeLimiter — timeout

```java
// Requiere CompletableFuture para poder cancelar el hilo
@TimeLimiter(name = "fraudCheck", fallbackMethod = "fallbackFraud")
public CompletableFuture<FraudResult> checkFraud(PaymentRequest req) {
    return CompletableFuture.supplyAsync(() -> fraudEngine.evaluate(req));
}

public CompletableFuture<FraudResult> fallbackFraud(PaymentRequest req, TimeoutException ex) {
    log.warn("Fraud check timeout for payment {}", req.getId());
    return CompletableFuture.completedFuture(FraudResult.requiresManualReview());
}
```

```yaml
resilience4j:
  timelimiter:
    instances:
      fraudCheck:
        timeoutDuration: 2s
        cancelRunningFuture: true
```

---

## 🔗 Combinar los 4 patrones — el uso real en banca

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
1. Bulkhead primero   → si no hay hueco, rechaza antes de hacer nada
2. CircuitBreaker     → si el circuito está abierto, rechaza sin esperar
3. Retry              → si falla, reintenta N veces
4. TimeLimiter último → si cada intento individual tarda demasiado, lo corta
```

---

## 📊 Monitorización — métricas en Grafana

```yaml
management:
  health:
    circuitbreakers:
      enabled: true
```

**Alertas que debes configurar:**
```
resilience4j_circuitbreaker_state          → Alerta si pasa a OPEN
resilience4j_circuitbreaker_failure_rate   → Alerta si > 40%
resilience4j_retry_calls_total             → Monitorizar reintentos excesivos
resilience4j_bulkhead_available_slots      → Alerta si llega a 0
resilience4j_timelimiter_timeout_total     → Alerta si > X timeouts/min
```

---

## Resumen — cuándo usar cada patrón

```
¿El servicio externo está CAÍDO o muy lento de forma sostenida?
    → Circuit Breaker

¿El fallo es PUNTUAL / transitorio (micro-corte de red)?
    → Retry con backoff exponencial

¿Un servicio lento puede CONSUMIR todos tus hilos?
    → Bulkhead

¿Una operación puede quedarse esperando PARA SIEMPRE?
    → TimeLimiter

En producción: los 4 juntos, en capas.
```

> 💬 **Para el entrevistador:** *"El objetivo es que un fallo en un servicio externo no se propague en cascada. Circuit Breaker para fallos sostenidos, Retry para transitorios, Bulkhead para aislar recursos, TimeLimiter para garantizar que ninguna operación se queda bloqueada indefinidamente. En banca los combino todos y los monitorizo en Grafana."*

