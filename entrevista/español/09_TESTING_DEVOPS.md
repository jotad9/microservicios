# 🧪 Testing & DevOps / Observabilidad

> [← Volver al índice](./README.md)

---

## Pregunta 25 — Testing con Kafka + Oracle en CI/CD (Testcontainers)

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
           DockerImageName.parse("confluentinc/cp-kafka:7.5.0"));

   @Container
   static OracleContainer oracle = new OracleContainer(
           DockerImageName.parse("gvenzl/oracle-xe:21-slim"));

   @DynamicPropertySource
   static void configureProperties(DynamicPropertyRegistry registry) {
      registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
      registry.add("spring.datasource.url", oracle::getJdbcUrl);
      registry.add("spring.datasource.username", oracle::getUsername);
      registry.add("spring.datasource.password", oracle::getPassword);
   }

   @Test
   void shouldPublishEventAfterPaymentCreation() {
      paymentService.createPayment(new PaymentRequest("ES12...", BigDecimal.TEN, "EUR"));

      ConsumerRecord<String, PaymentCreatedEvent> record =
              KafkaTestUtils.getSingleRecord(consumer, "bank.payments.v1", Duration.ofSeconds(10));

      assertThat(record.value().getAmount()).isEqualByComparingTo(BigDecimal.TEN);
   }
}
```

**¿Qué es `@DynamicPropertySource`?**

Es una anotación de Spring Test que permite **sobrescribir propiedades del `application.properties` en tiempo de ejecución**, justo cuando el test arranca — antes de que Spring levante el contexto de la aplicación.

```
El problema que resuelve:
  Testcontainers arranca Kafka en un puerto ALEATORIO (ej: 32891)
  Tu application.properties tiene: spring.kafka.bootstrap-servers=localhost:9092
  → Spring intentaría conectarse al puerto 9092 que NO existe en el test
  → El test falla antes de empezar

Con @DynamicPropertySource:
  1. Testcontainers arranca → le asigna el puerto 32891
  2. @DynamicPropertySource lee ese puerto del contenedor
  3. Sobreescribe spring.kafka.bootstrap-servers=localhost:32891
  4. Spring arranca conectándose al puerto correcto ✅
```

```java
@DynamicPropertySource
static void configureProperties(DynamicPropertyRegistry registry) {
   // kafka.getBootstrapServers() devuelve "localhost:32891" (el puerto real del contenedor)
   registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);

   // oracle.getJdbcUrl() devuelve "jdbc:oracle:thin:@localhost:49312/XE"
   registry.add("spring.datasource.url",      oracle::getJdbcUrl);
   registry.add("spring.datasource.username", oracle::getUsername);
   registry.add("spring.datasource.password", oracle::getPassword);
   //             ↑ nombre de la propiedad     ↑ Supplier<String>: se evalúa tarde,
   //                                            cuando el contenedor ya está listo
}
```

> Tiene que ser `static` porque Spring lo ejecuta **antes** de instanciar el test. En ese momento el contenedor ya está corriendo (porque `@Container static` también es estático) pero el contexto de Spring aún no ha arrancado.

---

**Mantener tests rápidos:**
- `@Container static` → un solo contenedor compartido entre todos los tests
- Tests unitarios para el 80% de los casos, integración solo para los flujos críticos
- Pipeline separado: unitarios en cada PR, integración en merge a main
- `@MockBean` para dependencias externas que no se están probando

---

## 🔴🟢🔵 TDD — Test Driven Development

> *"¿Cómo escribirías código con TDD?" es una pregunta muy típica para perfiles mid.*

---

### El patrón: Red → Green → Refactor

```
🔴 RED    → escribes el test PRIMERO, sin código de producción
             el test falla (rojo) porque la funcionalidad no existe todavía

🟢 GREEN  → escribes el MÍNIMO código posible para que el test pase
             no te preocupes de la calidad, solo haz que pase

🔵 REFACTOR → mejoras el código sin romper el test
               extraes métodos, eliminas duplicados, aplicas patrones
               el test sigue en verde todo el tiempo
```

---

### Ejemplo completo — Servicio de transferencia bancaria con TDD

**Iteración 1 — Caso básico: transferencia correcta**

```java
// 🔴 RED — Escribo el test primero
// El TransferService ni existe todavía → esto NI COMPILA
@Test
void shouldTransferMoneyBetweenAccounts() {
   // GIVEN
   Account origin = new Account("ES91...", BigDecimal.valueOf(1000));
   Account dest   = new Account("DE89...", BigDecimal.ZERO);

   // WHEN
   transferService.transfer(origin, dest, BigDecimal.valueOf(500));

   // THEN
   assertThat(origin.getBalance()).isEqualByComparingTo("500");
   assertThat(dest.getBalance()).isEqualByComparingTo("500");
}
```

```java
// 🟢 GREEN — Escribo el mínimo código para que compile y pase
// Ugly pero funciona → eso es lo que buscamos en este paso
public class TransferService {
   public void transfer(Account from, Account to, BigDecimal amount) {
      from.setBalance(from.getBalance().subtract(amount));
      to.setBalance(to.getBalance().add(amount));
   }
}
// ✅ Test en verde
```

```java
// 🔵 REFACTOR — Mejoro sin romper el test
// Extraigo la lógica a los propios objetos (principio Tell Don't Ask)
public class Account {
   public void debit(BigDecimal amount)  { this.balance = balance.subtract(amount); }
   public void credit(BigDecimal amount) { this.balance = balance.add(amount); }
}

public class TransferService {
   public void transfer(Account from, Account to, BigDecimal amount) {
      from.debit(amount);
      to.credit(amount);
   }
}
// ✅ Test sigue en verde, código más limpio
```

---

**Iteración 2 — Nuevo test: fondos insuficientes**

```java
// 🔴 RED — Añado el caso de error
@Test
void shouldThrowWhenInsufficientFunds() {
   Account origin = new Account("ES91...", BigDecimal.valueOf(100));
   Account dest   = new Account("DE89...", BigDecimal.ZERO);

   // La excepción no existe todavía → test en rojo
   assertThatThrownBy(() ->
           transferService.transfer(origin, dest, BigDecimal.valueOf(500))
   ).isInstanceOf(InsufficientFundsException.class)
           .hasMessageContaining("100");   // muestra el saldo disponible en el mensaje
}
```

```java
// 🟢 GREEN — Añado la validación mínima
public void transfer(Account from, Account to, BigDecimal amount) {
   if (from.getBalance().compareTo(amount) < 0) {
      throw new InsufficientFundsException(
              "Saldo insuficiente: disponible " + from.getBalance());
   }
   from.debit(amount);
   to.credit(amount);
}
// ✅ Los dos tests en verde
```

```java
// 🔵 REFACTOR — La validación va mejor en Account (es responsabilidad suya)
public class Account {
   public void debit(BigDecimal amount) {
      if (balance.compareTo(amount) < 0) {
         throw new InsufficientFundsException("Saldo insuficiente: " + balance);
      }
      this.balance = balance.subtract(amount);
   }
}

public class TransferService {
   public void transfer(Account from, Account to, BigDecimal amount) {
      from.debit(amount);    // la validación está encapsulada aquí
      to.credit(amount);
   }
}
// ✅ Los dos tests siguen en verde, mejor diseño
```

---

**Iteración 3 — Importe negativo o cero**

```java
// 🔴 RED
@Test
void shouldRejectNegativeOrZeroAmount() {
   Account origin = new Account("ES91...", BigDecimal.valueOf(1000));
   Account dest   = new Account("DE89...", BigDecimal.ZERO);

   assertThatThrownBy(() ->
           transferService.transfer(origin, dest, BigDecimal.ZERO)
   ).isInstanceOf(IllegalArgumentException.class);

   assertThatThrownBy(() ->
           transferService.transfer(origin, dest, BigDecimal.valueOf(-100))
   ).isInstanceOf(IllegalArgumentException.class);
}

// 🟢 GREEN
public void transfer(Account from, Account to, BigDecimal amount) {
   if (amount.compareTo(BigDecimal.ZERO) <= 0) {
      throw new IllegalArgumentException("El importe debe ser positivo");
   }
   from.debit(amount);
   to.credit(amount);
}
// ✅ Los tres tests en verde
```

---

### La estructura AAA — cómo se escribe cada test

```java
@Test
void shouldSettlePaymentWhenFundsAvailable() {

   // ── ARRANGE (Given) ─────────────────────────────────────────────────────
   // Prepara el estado inicial: objetos, mocks, datos
   Account account = new Account("ES91...", BigDecimal.valueOf(1000));
   Payment payment = Payment.pending("pay_1", BigDecimal.valueOf(200), "EUR");
   when(accountRepo.findByIban("ES91...")).thenReturn(Optional.of(account));

   // ── ACT (When) ──────────────────────────────────────────────────────────
   // Ejecuta UNA SOLA acción — lo que estás probando
   paymentService.settle(payment);

   // ── ASSERT (Then) ───────────────────────────────────────────────────────
   // Verifica el resultado — puede haber varios asserts del MISMO comportamiento
   assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SETTLED);
   assertThat(account.getBalance()).isEqualByComparingTo("800");
   verify(eventPublisher).publish(any(PaymentSettledEvent.class));
}
```

---

### Mocks con Mockito — lo que más usarás

```java
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

   @Mock
   private AccountRepository accountRepo;    // Mockito crea un objeto falso

   @Mock
   private EventPublisher eventPublisher;

   @InjectMocks
   private PaymentService paymentService;    // inyecta los mocks automáticamente

   @Test
   void shouldPublishEventOnSuccess() {
      // Configurar el mock — "cuando llamen a esto, devuelve aquello"
      when(accountRepo.findByIban("ES91..."))
              .thenReturn(Optional.of(new Account("ES91...", BigDecimal.valueOf(1000))));

      paymentService.processPayment(new PaymentRequest("ES91...", BigDecimal.TEN));

      // Verificar que se llamó al publisher exactamente una vez
      verify(eventPublisher, times(1)).publish(any(PaymentCreatedEvent.class));

      // Verificar que NO se llamó al servicio de fraude (no era necesario)
      verify(fraudService, never()).check(any());
   }

   @Test
   void shouldThrowWhenAccountNotFound() {
      when(accountRepo.findByIban(anyString())).thenReturn(Optional.empty());

      assertThatThrownBy(() ->
              paymentService.processPayment(new PaymentRequest("ES91...", BigDecimal.TEN))
      ).isInstanceOf(AccountNotFoundException.class);

      // Verificar que con cuenta no encontrada NUNCA se publica evento
      verifyNoInteractions(eventPublisher);
   }
}
```

---

### 🆚 Mockito vs JUnit — ¿son lo mismo?

No. Resuelven problemas distintos y **se usan juntos**, no uno en vez del otro — es la confusión más típica al empezar con testing en Java.

| | JUnit | Mockito |
|---|---|---|
| **Qué es** | El *framework de testing* — el motor que descubre, ejecuta y evalúa tus tests | Una *librería de mocking* — crea objetos falsos ("dobles") |
| **Qué te da** | `@Test`, `@BeforeEach`, `@AfterEach`, el ciclo de vida del test, y las aserciones básicas (`assertEquals`, `assertThrows`...) | `@Mock`, `@InjectMocks`, `when(...).thenReturn(...)`, `verify(...)` |
| **Responde a** | "¿Este método hace lo que debería?" | "¿Cómo pruebo esta clase SIN arrastrar sus dependencias reales (BD, APIs, colas)?" |
| **Sin el otro** | Puedes escribir tests, pero si `PaymentService` depende de un `AccountRepository` conectado a Oracle, tu test unitario necesitaría una BD real levantada | Puedes crear un mock, pero necesitas un framework que descubra la clase de test, la ejecute y decida si pasó o falló — Mockito no tiene sentido sin JUnit (u otro test runner) |

**Por qué se combinan — el mismo test anotado:**

```java
@ExtendWith(MockitoExtension.class)   // ← JUnit 5: engancha el motor de Mockito al ciclo de vida del test
class PaymentServiceTest {

    @Mock                              // ← Mockito: crea un AccountRepository falso, sin BD real
    private AccountRepository accountRepo;

    @InjectMocks                       // ← Mockito: inyecta ese mock dentro de PaymentService
    private PaymentService paymentService;

    @Test                              // ← JUnit: marca este método como un test y lo ejecuta
    void shouldThrowWhenAccountNotFound() {
        when(accountRepo.findByIban(anyString()))     // ← Mockito: programa el comportamiento del mock
            .thenReturn(Optional.empty());

        assertThatThrownBy(() ->                        // ← JUnit/AssertJ: verifica el resultado
            paymentService.processPayment(new PaymentRequest("ES91...", BigDecimal.TEN))
        ).isInstanceOf(AccountNotFoundException.class);
    }
}
```

**Analogía simple:** JUnit es el escenario y el director — organiza qué se ejecuta, cuándo, y decide si el test pasa o falla. Mockito es el attrezzo — sustituye a los "actores" reales (el repositorio conectado a Oracle, el cliente HTTP de otro microservicio, el publisher de Kafka) por dobles controlables, para que puedas probar tu clase **en aislamiento total**, sin levantar infraestructura.

**Frase para el entrevistador:**
> *"JUnit es el framework que estructura y ejecuta mis tests: `@Test`, ciclo de vida, aserciones. Mockito es la librería que uso dentro de esos tests para aislar la clase bajo prueba, sustituyendo sus dependencias —repositorios, clientes HTTP, publishers de eventos— por dobles controlables con `when()`/`verify()`. No compiten entre sí: en un test unitario típico uso JUnit para la estructura y Mockito para el aislamiento de dependencias."*

---

### Pirámide de tests — cuánto de cada tipo

```
        /\
       /  \         E2E / Contrato (Pact)     → pocos, lentos, costosos
      /────\        (verifican el sistema completo)
     /      \
    /────────\      Integración (Testcontainers) → moderados
   /          \     (verifican BD, Kafka, APIs reales)
  /────────────\
 /              \   Unitarios (JUnit + Mockito)   → MUCHOS, rápidos, baratos
/________________\  (verifican la lógica de negocio aislada)
```

```
Regla práctica para banca:
  ~70% unitarios  → toda la lógica de dominio, validaciones, cálculos
  ~20% integración → flujos críticos con BD/Kafka reales (Testcontainers)
  ~10% contrato   → APIs que consumen otros equipos (Pact)
```

---

### 📌 Resumen para decirle al entrevistador sobre TDD

> *"Con TDD sigo el ciclo Red-Green-Refactor: primero escribo el test que describe el comportamiento que quiero —en ese momento el test falla porque la funcionalidad no existe—, luego escribo el mínimo código para que pase, y finalmente refactorizo sin romper el test. En código bancario esto es especialmente valioso porque cada iteración me fuerza a pensar en los casos límite —importe negativo, fondos insuficientes, cuenta inexistente— antes de escribir la implementación. El beneficio real no es el coverage, sino que el diseño emerge de los tests: si un test es difícil de escribir, el código está mal acoplado."*

---

## Pregunta 26 — Test de contrato (Pact) vs Test de integración clásico

| | Test de integración clásico | Test de contrato (Pact) |
|---|---|---|
| **Quién levanta** | Ambos servicios reales | Cada servicio corre solo |
| **Velocidad** | Lento | Rápido |
| **Qué verifica** | El sistema completo | El contrato entre dos servicios |
| **Cuándo rompe** | Con cualquier cambio | Solo cuando cambia el contrato |
| **Detección** | En entorno de integración | En el build de cada servicio |

**Flujo con Pact:**
```
Consumer define qué espera → genera pact file (JSON)
Producer verifica que cumple el pact file → si no, falla el build
Pact Broker almacena los contratos y versiones
```

```java
@Pact(consumer = "notification-service", provider = "payment-service")
public RequestResponsePact createPact(PactDslWithProvider builder) {
    return builder
        .given("a payment exists")
        .uponReceiving("a request for payment status")
            .path("/v1/payments/pay_123").method("GET")
        .willRespondWith()
            .status(200)
            .body(new PactDslJsonBody()
                .stringType("paymentId", "pay_123")
                .stringMatcher("status", "PENDING|SETTLED|FAILED", "SETTLED")
                .decimalType("amount", 100.00))
        .toPact();
}
```

> En un ecosistema con 10+ microservicios, mantener un entorno de integración siempre activo es costoso y frágil. Pact detecta incompatibilidades en el build de cada servicio, sin desplegar nada.

---

## Pregunta 27 — Coverage en código financiero

> **El número de coverage es una métrica secundaria, no el objetivo.**

```
80% coverage puede ser insuficiente.
60% bien diseñado puede ser superior.
```

**Lo que importa más:**

| Métrica | Por qué |
|---|---|
| **Mutation testing (PIT)** | Un test sin assert da 100% coverage pero no detecta nada |
| **Cobertura de ramas** | Más importante que líneas en lógica condicional financiera |
| **Tests de casos límite** | Importes negativos, overflow, fechas límite |
| **Tests de reglas de negocio** | Todas las reglas del dominio, no solo el happy path |

```java
// ❌ Test inútil — 100% coverage pero detecta 0 bugs
@Test
void calculateInterest() {
    BigDecimal result = interestService.calculate(new LoanRequest(10000, 0.05, 12));
    assertNotNull(result);  // Este assert no verifica nada útil
}

// ✅ Test real
@Test
void calculateInterest_shouldApplyMonthlyCompounding() {
    BigDecimal result = interestService.calculate(new LoanRequest(10000, 0.05, 12));
    assertThat(result).isEqualByComparingTo(new BigDecimal("10511.62"));
}
```

---

## Pregunta 28 — Distributed Tracing con OpenTelemetry

```yaml
management:
  tracing:
    sampling:
      probability: 1.0   # 100% en dev, 0.1 en prod
  otlp:
    tracing:
      endpoint: http://tempo:4318/v1/traces
```

```java
// Spring Boot 3 instrumenta automáticamente: HTTP, Kafka, JPA, RestTemplate
// Custom span para lógica crítica:
@Service
public class FraudCheckService {
    private final Tracer tracer;

    public FraudCheckResult check(PaymentRequest req) {
        Span span = tracer.nextSpan().name("fraud-check").start();
        try (Tracer.SpanInScope ws = tracer.withSpan(span)) {
            span.tag("payment.amount", req.getAmount().toString());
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

---

## Pregunta 29 — Health checks y métricas para detección temprana

```yaml
management:
  endpoint:
    health:
      show-details: always
      probes:
        enabled: true   # /actuator/health/liveness y /actuator/health/readiness
  endpoints:
    web:
      exposure:
        include: health, metrics, prometheus
```

**Health check custom (consumer lag de Kafka):**
```java
@Component
public class KafkaHealthIndicator implements HealthIndicator {
    @Override
    public Health health() {
        long lag = kafkaConsumerMetrics.getConsumerLag("payment-events");
        if (lag > 10_000) {
            return Health.degraded()
                .withDetail("consumerLag", lag)
                .withDetail("message", "Consumer lag is critical")
                .build();
        }
        return Health.up().withDetail("consumerLag", lag).build();
    }
}
```

**Métricas que deben generar alertas:**
```java
// Tasa de errores de pagos (alerta si > 1%)
Counter.builder("payments.failed").tag("reason", reason).register(meterRegistry);

// Latencia (alerta si p99 > 100ms)
Timer.builder("payment.processing.duration")
    .publishPercentiles(0.5, 0.95, 0.99)
    .register(meterRegistry);

// HikariCP expone automáticamente: hikaricp.connections.pending (alerta si > 5)
// Kafka: kafka.consumer.fetch.manager.records.lag.max (alerta si > 5000)
```

---

## Pregunta 30 — Rollback urgente en producción

**Estrategias preventivas:**
```
1. Contract tests (Pact)  → detectar la rotura ANTES del deploy
2. Canary deployment      → 5% del tráfico a la nueva versión primero
3. Feature flags          → desactivar sin redesplegar
4. Blue/Green deployment  → la versión anterior siempre lista
```

**Protocolo de rollback urgente:**
```
00:00 → Deploy completado de v2.1.0
00:05 → Alerta Grafana: error_rate > 5%
00:06 → Diagnóstico: NullPointerException en PaymentMapper para pagos en USD
00:07 → Decisión: ROLLBACK (30s) en vez de hotfix (30min)
```

```bash
kubectl rollout undo deployment/payment-service -n banking
kubectl rollout status deployment/payment-service -n banking
# "deployment successfully rolled out"
```

```
00:09 → Grafana: error rate vuelve a 0.1% ✅
00:10 → Comunicar: "Rollback completado. Sistema estable. Investigando causa raíz."

POST-MORTEM:
  → Reproducir el bug con un test: shouldHandleUsdPayments()
  → Fix + test verde → PR → code review
  → Nuevo deploy con canary al 5% del tráfico
```

**Configuración K8s para rollback instantáneo:**
```yaml
spec:
  revisionHistoryLimit: 5      # Guarda las últimas 5 versiones
  strategy:
    type: RollingUpdate
    rollingUpdate:
      maxSurge: 1              # Levanta 1 pod nuevo antes de matar el viejo
      maxUnavailable: 0        # Nunca baja la capacidad → zero downtime
```

```bash
kubectl rollout history deployment/payment-service  # Ver historial
kubectl rollout undo deployment/payment-service --to-revision=3  # Versión específica
```


---

## 📊 Cómo ver tus métricas en Grafana — De cero a dashboard

> *Esta sección explica el flujo completo: Spring Boot → Prometheus → Grafana. Es lo que te preguntarán cuando digan "¿cómo instrumentas un servicio en producción?"*

---

### 🔁 El flujo completo

```
Tu microservicio Spring Boot
        │
        │  expone métricas en /actuator/prometheus (formato texto)
        │  ejemplo: payment_processing_duration_seconds_count 1423
        ▼
    Prometheus
        │
        │  cada 15s hace un "scrape" (GET) a /actuator/prometheus
        │  guarda los datos en su base de datos de series temporales
        ▼
      Grafana
        │
        │  conectado a Prometheus como "data source"
        │  tú creas dashboards con gráficas, alertas, etc.
        ▼
   Tu pantalla con gráficas en tiempo real ✅
```

---

### Paso 1 — Dependencias en Spring Boot (pom.xml)

```xml
<!-- Micrometer: la librería que genera las métricas -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- El "puente" entre Micrometer y Prometheus -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
</dependency>
```

---

### Paso 2 — Configurar application.properties

```properties
# Exponer el endpoint que Prometheus va a leer
management.endpoints.web.exposure.include=health,prometheus,metrics
management.endpoint.prometheus.enabled=true

# Opcional: nombre de tu app (aparece en las gráficas)
spring.application.name=payment-service
```

Ahora si abres `http://localhost:8080/actuator/prometheus` verás algo así:

```
# HELP jvm_memory_used_bytes The amount of used memory
jvm_memory_used_bytes{area="heap",id="G1 Eden Space"} 4.5875456E7

# HELP http_server_requests_seconds
http_server_requests_seconds_count{method="POST",uri="/pagos",status="200"} 1423.0
http_server_requests_seconds_sum{method="POST",uri="/pagos",status="200"} 71.5
```

Spring Boot genera esto **automáticamente** sin que escribas nada más: JVM, HTTP, Kafka, JPA, HikariCP...

---

### Paso 3 — Métricas personalizadas para tu lógica de negocio

```java
@Service
public class PaymentService {

    private final Counter paymentsSuccess;
    private final Counter paymentsFailed;
    private final Timer   processingTimer;

    public PaymentService(MeterRegistry registry) {
        // Contadores — cuántas veces ocurre algo
        this.paymentsSuccess = Counter.builder("payments.processed")
            .tag("status", "success")
            .description("Pagos procesados correctamente")
            .register(registry);

        this.paymentsFailed = Counter.builder("payments.processed")
            .tag("status", "failed")
            .register(registry);

        // Timer — cuánto tarda algo (p50, p95, p99)
        this.processingTimer = Timer.builder("payment.processing.duration")
            .publishPercentiles(0.5, 0.95, 0.99)   // mediana, p95, p99
            .register(registry);
    }

    public PaymentResponse process(PaymentRequest request) {
        return processingTimer.record(() -> {  // ← mide el tiempo automáticamente
            try {
                PaymentResponse response = doProcess(request);
                paymentsSuccess.increment();
                return response;
            } catch (Exception e) {
                paymentsFailed.increment();
                throw e;
            }
        });
    }
}
```

Esto genera en `/actuator/prometheus`:
```
payments_processed_total{status="success"} 1419.0
payments_processed_total{status="failed"} 4.0
payment_processing_duration_seconds{quantile="0.99"} 0.087   ← p99 = 87ms
```

---

### Paso 4 — Levantar Prometheus + Grafana con Docker Compose

```yaml
# docker-compose.yml (añadir a tu proyecto)
services:

  prometheus:
    image: prom/prometheus:latest
    ports:
      - "9090:9090"
    volumes:
      - ./prometheus.yml:/etc/prometheus/prometheus.yml
    # http://localhost:9090 → UI de Prometheus (puedes hacer queries manuales)

  grafana:
    image: grafana/grafana:latest
    ports:
      - "3000:3000"
    environment:
      - GF_SECURITY_ADMIN_PASSWORD=admin
    volumes:
      - grafana-data:/var/lib/grafana
    # http://localhost:3000 → usuario: admin / contraseña: admin

volumes:
  grafana-data:
```

**Archivo `prometheus.yml` — le dice a Prometheus dónde hacer scrape:**

```yaml
global:
  scrape_interval: 15s    # cada 15 segundos consulta a los servicios

scrape_configs:
  - job_name: 'payment-service'
    static_configs:
      - targets: ['host.docker.internal:8080']   # tu Spring Boot corriendo local
    metrics_path: '/actuator/prometheus'

  - job_name: 'order-service'
    static_configs:
      - targets: ['host.docker.internal:8081']
    metrics_path: '/actuator/prometheus'

  # En producción con K8s, Prometheus autodescubre los pods con anotaciones:
  # annotations:
  #   prometheus.io/scrape: "true"
  #   prometheus.io/path: "/actuator/prometheus"
  #   prometheus.io/port: "8080"
```

---

### Paso 5 — Crear un Dashboard en Grafana

1. Abre `http://localhost:3000` → admin/admin
2. **Configuration → Data Sources → Add data source → Prometheus**
   - URL: `http://prometheus:9090`
   - Clic en "Save & Test" → debería decir "Data source is working"
3. **Dashboards → New Dashboard → Add panel**
4. En el campo de query escribe (lenguaje PromQL):

**Gráfica de tasa de errores:**
```promql
rate(payments_processed_total{status="failed"}[5m])
/
rate(payments_processed_total[5m])
* 100
```
→ Muestra el % de pagos fallidos en los últimos 5 minutos

**Latencia p99:**
```promql
histogram_quantile(0.99,
  rate(payment_processing_duration_seconds_bucket[5m])
)
* 1000
```
→ Muestra cuánto tardan los pagos más lentos (en ms)

**Peticiones por segundo:**
```promql
rate(http_server_requests_seconds_count{uri="/pagos"}[1m])
```

**Conexiones de BD activas:**
```promql
hikaricp_connections_active{pool="HikariPool-1"}
```

**Consumer lag de Kafka:**
```promql
kafka_consumer_fetch_manager_records_lag_max
```

---

### Paso 6 — Alertas en Grafana

En lugar de mirar el dashboard manualmente, Grafana puede enviarte una alerta a Slack/email/PagerDuty:

```
Panel → Edit → Alert → Create alert rule

Condición: 
  WHEN: avg() OF query(A, 5m, now) IS ABOVE 5
  → si el error rate supera el 5% → ALERTAR

Notification channel: Slack → #incidencias-prod
```

---

### 🎁 Truco — Dashboard listo en 2 minutos

En lugar de crear el dashboard desde cero, importa uno ya hecho:

1. **Dashboards → Import → ID: `4701`** → JVM (Micrometer) — métricas de la JVM
2. **ID: `12900`** → Spring Boot Statistics — HTTP, errores, latencia
3. **ID: `7589`** → Kafka Consumer — lag, offsets, throughput

Estos dashboards son de la comunidad Grafana y funcionan directamente con Spring Boot + Micrometer.

---

### 📌 Resumen para decirle al entrevistador

> *"Para observabilidad uso el stack Micrometer + Prometheus + Grafana. Spring Boot con la dependencia `micrometer-registry-prometheus` expone automáticamente métricas de JVM, HTTP, JPA e HikariCP en `/actuator/prometheus`. Prometheus hace scrape cada 15 segundos y Grafana visualiza esos datos con dashboards y alertas. Para métricas de negocio registro `Counter` y `Timer` directamente en el servicio —por ejemplo, mido el p99 de latencia de procesamiento de pagos y tengo una alerta que dispara a Slack si supera los 100ms o si la tasa de error supera el 1%."*