# ⚡ Rendimiento y Baja Latencia

> [← Volver al índice](./README.md)

---

## Pregunta 22 — Perfilado con picos de latencia en producción

**Proceso de investigación por capas:**

```
1. SÍNTOMA:  latencia p99 > 500ms
2. MÉTRICAS: Grafana + Micrometer → ¿CPU? ¿Memoria? ¿GC? ¿DB pool exhausted?
3. TRAZAS:   Jaeger/Zipkin → ¿En qué span está el tiempo? ¿DB? ¿Kafka? ¿API externa?
4. PROFILER: async-profiler → flame graph → ¿qué método consume CPU/threads?
```

**Micrometer + custom metric:**
```java
@Timed(value = "payment.processing.time", percentiles = {0.5, 0.95, 0.99})
public PaymentResponse processPayment(PaymentRequest req) { ... }
```

**OpenTelemetry distributed tracing:**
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
      probability: 0.1   # 10% en prod, 100% al investigar
  otlp:
    tracing:
      endpoint: http://tempo:4318/v1/traces
```

**Causas comunes y soluciones:**

| Causa | Cómo detectar | Solución |
|---|---|---|
| GC Stop-the-World | `jstat -gcutil` / GC logs | ZGC / Shenandoah, ajustar heap |
| Connection pool agotado | `hikaricp.connections.pending` en Grafana | Aumentar pool, revisar conexiones lentas |
| Lock contention en BD | `pg_stat_activity` / AWR Oracle | Reducir tiempo de transacción, índices |
| N+1 queries | `datasource-proxy` cuenta queries por request | FETCH JOIN / EntityGraph |
| Thread pool saturado | `actuator/metrics/executor.*` | Ajustar `server.tomcat.threads.max` |

---

## Pregunta 23 — Caching: Redis + Caffeine

**Estrategia multicapa:**
```
Request → [Caffeine L1 — in-memory, <1ms] → HIT → Response
              ↓ MISS
          [Redis L2 — distribuido, ~1-5ms] → HIT → Response + repopula L1
              ↓ MISS
          [Base de Datos]                  → Response + repopula Redis + Caffeine
```

**Caffeine (L1 — local por instancia):**
```java
@Bean
public CacheManager cacheManager() {
    CaffeineCacheManager manager = new CaffeineCacheManager("exchangeRates", "accountLimits");
    manager.setCaffeine(Caffeine.newBuilder()
        .maximumSize(1_000)
        .expireAfterWrite(30, TimeUnit.SECONDS)   // TTL corto en datos financieros
        .recordStats()
    );
    return manager;
}
```

**Redis (L2 — distribuido, compartido entre pods):**
```java
@Cacheable(value = "exchangeRates", key = "#currency", unless = "#result == null")
public ExchangeRate getExchangeRate(String currency) {
    return externalFxService.fetchRate(currency);
}

@CacheEvict(value = "exchangeRates", key = "#currency")
public void invalidateRate(String currency) { }
```

**Evitar Cache Stampede** (cuando muchas keys expiran a la vez y todos van a la BD):
```java
// Probabilistic Early Expiration: si queda poco TTL, renovar en background
public ExchangeRate getWithJitter(String currency) {
    ExchangeRate cached = redis.get("rate:" + currency);
    long ttl = redis.ttl("rate:" + currency);

    if (cached != null) {
        if (ttl < 30 && Math.random() < 0.5) {
            refreshAsync(currency);  // Renueva en background, no bloquea
        }
        return cached;
    }
    return fetchAndCache(currency);
}
```

**Política de TTL para datos financieros:**

| Dato | TTL | Motivo |
|---|---|---|
| Saldo de cuenta | NO cachear (o < 5s) | Crítico: puede cambiar en cualquier momento |
| Tipo de cambio | 30s | Aceptable para la mayoría de productos |
| Límites de tarjeta | Invalidación por evento | Actualizar tras cada transacción |
| Tarifas de productos | 1 hora | Cambian raramente |

---

## Pregunta 24 — Diseñar un servicio para 10.000 TPS y < 50ms p99

**Arquitectura:**
```
[Load Balancer]
      ↓
[payment-service × N pods] — Stateless (escala horizontal)
      ↓
[Redis Cluster]             — Idempotency keys, estado en vuelo
      ↓
[Oracle RAC / PgBouncer]    — Pool de conexiones optimizado
      ↓
[Kafka]                     — Buffer asíncrono para persistencia
```

**Configuraciones críticas:**
```yaml
spring:
  datasource:
    hikari:
      maximum-pool-size: 50         # (TPS / pods) × latencia_media_db
      minimum-idle: 10
      connection-timeout: 5000      # Falla rápido si no hay conexión
      max-lifetime: 1800000

server:
  tomcat:
    threads:
      max: 400
      min-spare: 50
    accept-count: 100
```

**Operaciones asíncronas para maximizar throughput:**
```java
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

**Validación de SLA en CI (k6 / Gatling):**
```yaml
thresholds:
  http_req_duration:
    - "p(99)<50"      # p99 < 50ms
  http_req_failed:
    - "rate<0.001"    # < 0.1% error rate
```

---

## Stack de observabilidad completo

```
Spring Boot → OpenTelemetry Collector
                    ↓                ↓                ↓
                Tempo           Prometheus          Loki
               (trazas)         (métricas)          (logs)
                    ↓                ↓                ↓
                          Grafana
                   (correlación trace + metric + log)
```

**Métricas imprescindibles en el dashboard:**
- Tasa de requests y errores (RED: Rate, Errors, Duration)
- Latencia p50 / p95 / p99
- JVM: heap, GC pauses, threads activos
- HikariCP: conexiones activas, en espera, timeout
- Kafka: consumer lag por topic y grupo
- Circuit breaker: estado OPEN/CLOSED/HALF-OPEN

