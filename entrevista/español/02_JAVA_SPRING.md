# ☕ Java & Spring Boot

> [← Volver al índice](./README.md)

---
### "¿Qué es la POO (Programación Orientada a Objetos)? Explícame sus pilares"

POO = modelar el software como **objetos** que combinan **datos (atributos)** y **comportamiento (métodos)**, en lugar de funciones sueltas que manipulan datos sueltos.

```
Clase   → el MOLDE / plano (define atributos y métodos)
Objeto  → una INSTANCIA concreta de esa clase (new Account(...))
```

```java
public class Account {                       // clase
    private String iban;                     // atributos (estado)
    private BigDecimal balance;

    public void deposit(BigDecimal amount) { // método (comportamiento)
        this.balance = this.balance.add(amount);
    }
}

Account a = new Account();                   // objeto
```

---

#### Los 4 pilares

**1. Encapsulación** — ocultar el estado interno y exponer solo lo necesario mediante métodos. Protege la integridad de los datos.

```java
public class Account {
    private BigDecimal balance;              // nadie lo toca desde fuera

    public void withdraw(BigDecimal amount) {
        if (amount.compareTo(balance) > 0) {
            throw new InsufficientFundsException(iban);   // la regla de negocio vive AQUÍ
        }
        balance = balance.subtract(amount);
    }
    public BigDecimal getBalance() { return balance; }    // sin setBalance() público
}
// ❌ account.balance = -5000;   → no compila
// ✅ account.withdraw(...)      → pasa siempre por la validación
```

**2. Herencia** — una clase hija reutiliza y extiende a una clase padre (`extends`). Relación **"es un"**.

```java
public abstract class Account {
    protected String iban;
    protected BigDecimal balance;
    public abstract BigDecimal calculateFee();
}

public class SavingsAccount extends Account {
    @Override
    public BigDecimal calculateFee() { return BigDecimal.ZERO; }
}

public class CurrentAccount extends Account {
    @Override
    public BigDecimal calculateFee() { return new BigDecimal("2.50"); }
}
```

**3. Polimorfismo** — el mismo mensaje, distinto comportamiento según el tipo real del objeto. Se resuelve **en ejecución** (dynamic dispatch).

```java
List<Account> accounts = List.of(new SavingsAccount(), new CurrentAccount());

for (Account acc : accounts) {
    acc.calculateFee();   // cada una ejecuta SU versión, sin if/else ni instanceof
}

// Overriding (sobrescritura) → polimorfismo en ejecución (hijo redefine al padre)
// Overloading (sobrecarga)   → mismo nombre, distintos parámetros, se resuelve en compilación
```

**4. Abstracción** — mostrar **qué** hace algo y ocultar **cómo** lo hace. Se logra con interfaces y clases abstractas.

```java
public interface PaymentGateway {
    PaymentResult charge(PaymentRequest req);   // el QUÉ
}

@Service class StripeGateway implements PaymentGateway { ... }   // el CÓMO (uno de varios)
@Service class RedsysGateway implements PaymentGateway { ... }

// El servicio depende de la abstracción, no de la implementación:
public class PaymentService {
    private final PaymentGateway gateway;        // inyección por constructor
}
```

> Esto es exactamente lo que hace Spring con la **inyección de dependencias**: tú programas contra interfaces y el contenedor decide qué implementación inyectar.

---

#### Preguntas de seguimiento típicas

**¿Clase abstracta vs interfaz?**

```
Clase abstracta:  puede tener estado (atributos) y constructor, métodos con y sin implementar.
                  Una clase solo puede extender UNA. Úsala para compartir código/estado entre
                  clases muy relacionadas ("es un").

Interfaz:         define un CONTRATO (desde Java 8 admite default/static methods, sin estado).
                  Una clase puede implementar VARIAS. Úsala para capacidades o roles
                  ("puede hacer"): Comparable, Serializable, PaymentGateway.
```

**¿Herencia o composición?**

```java
// Herencia → "es un"      (Savings ES UNA Account)
// Composición → "tiene un" (PaymentService TIENE UN PaymentGateway)

// Regla de oro: "Favorece composición sobre herencia".
// La herencia acopla fuerte hijo-padre y rompe fácilmente si el padre cambia.
// La composición es más flexible, fácil de testear (mocks) y es el modelo de Spring.
```

**¿Qué es `this` y `super`?**

```java
this.balance   → atributo de ESTE objeto
super.method() → llama a la versión del PADRE
super(...)     → llama al constructor del padre (debe ser la primera línea)
```

**¿Qué modificadores de acceso hay?**

```
private    → solo dentro de la propia clase
(default)  → mismo paquete
protected  → mismo paquete + clases hijas
public     → cualquiera
```

**¿Qué relación tiene la POO con SOLID?**

```
S – Single Responsibility → una clase, una razón para cambiar
O – Open/Closed           → abierto a extensión (polimorfismo), cerrado a modificación
L – Liskov Substitution   → un hijo debe poder sustituir al padre sin romper nada
I – Interface Segregation → interfaces pequeñas y específicas
D – Dependency Inversion  → depender de abstracciones, no de clases concretas
```

> Respuesta clave de entrevista: "La POO organiza el código en objetos con estado y comportamiento. Sus 4 pilares son **encapsulación** (proteger el estado), **herencia** (reutilizar), **polimorfismo** (mismo contrato, distinto comportamiento) y **abstracción** (ocultar el cómo). En la práctica, en Spring uso interfaces + inyección de dependencias y prefiero composición sobre herencia."
## Pregunta 6 — `@Transactional(propagation = REQUIRES_NEW)` vs `REQUIRED`

| | `REQUIRED` (default) | `REQUIRES_NEW` |
|---|---|---|
| Si hay transacción activa | Se une a ella | La suspende y abre una nueva |
| Commit/Rollback | Comparte el destino de la transacción padre | Independiente |
| Caso de uso | Operaciones de la misma unidad de trabajo | Cuando necesitas que algo persista aunque el padre falle |

**Caso de uso concreto en banca — Auditoría de intentos fallidos:**

```java
@Service
public class PaymentService {

    @Transactional  // REQUIRED: si falla, hace rollback de TODO, incluido el log de auditoría
    public void processPayment(PaymentRequest req) {
        validateFunds(req);          // Puede lanzar InsufficientFundsException
        debitAccount(req);
        auditService.logAttempt(req, "SUCCESS");  // ⚠️ Se deshace si hay rollback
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

> En banca, la auditoría **siempre debe persistir** aunque la operación de negocio falle. Con `REQUIRES_NEW` el log de auditoría tiene su propia transacción → sobrevive al rollback del pago.

---

## Pregunta 7 — Gestión de configuración sensible en Spring Boot distribuido

**Estrategia en capas:**

```
Desarrollo local   → application.properties (sin secretos reales)
CI/CD pipeline     → Variables de entorno inyectadas (GitHub Actions secrets)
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
```

**Buenas prácticas:**
- **Rotación automática**: Vault renueva tokens dinámicos sin reiniciar la app.
- **Nunca en Git**: pre-commit hooks con `detect-secrets`.
- **Secrets en K8s**: `ExternalSecrets Operator` sincroniza Vault → Kubernetes Secrets.

---

## Pregunta 8 — Spring WebFlux vs Spring MVC

**Spring MVC (bloqueante):**
```
Request → Thread del pool (Tomcat, ~200 threads) → Hilo bloqueado esperando BD/API
```
- 200 hilos = máximo 200 requests concurrentes en espera.

**Spring WebFlux (no bloqueante):**
```
Request → Event Loop (Netty, pocos hilos = nº CPUs) → Suscribe sin bloquear
```
- Unos pocos hilos atienden miles de requests concurrentes.

**¿Cuándo WebFlux en banca?**

```java
// Consulta de posición global: agrega 5 servicios en PARALELO
@GetMapping("/v1/accounts/{id}/position")
public Mono<GlobalPosition> getPosition(@PathVariable String id) {
    return Mono.zip(
        accountClient.getBalance(id),
        loansClient.getPendingLoans(id),
        cardsClient.getActiveCards(id),
        depositsClient.getDeposits(id),
        investmentClient.getPortfolio(id)
    ).map(tuple -> GlobalPosition.from(tuple));
    // Tiempo total ≈ max(latencia individual), NO suma de todas
}
```

> Elegiría **WebFlux** en servicios de consulta con muchas llamadas I/O paralelas.
> Elegiría **MVC** en servicios con lógica compleja, transacciones JPA y equipos sin experiencia reactiva.

---

## Pregunta 9 — Versionado de APIs REST con consumidores en producción

```
Opción A: URI path    → /v1/payments  /v2/payments     ✅ Más clara, recomendada
Opción B: Header      → Accept: application/vnd.bank.v2+json
Opción C: Query param → /payments?version=2             ❌ No semántica REST
```

**Proceso para un breaking change:**
```
1. Publicar /v2 en paralelo con /v1
2. Notificar con header Sunset en /v1
3. Período de convivencia: mínimo 3-6 meses en banca
4. Monitorizar tráfico en /v1 hasta que llegue a 0
5. Retirar /v1 con comunicación formal
```

```java
@GetMapping
public ResponseEntity<List<PaymentV1Dto>> getPayments() {
    return ResponseEntity.ok()
        .header("Sunset", "Sat, 31 Dec 2026 23:59:59 GMT")
        .header("Deprecation", "true")
        .header("Link", "</v2/payments>; rel=\"successor-version\"")
        .body(paymentService.findAllV1());
}
```

**Reglas de compatibilidad hacia atrás:**
- Nunca eliminar campos del response (solo añadir nuevos).
- Nunca hacer obligatorio un campo que antes era opcional.
- Usar `@JsonIgnoreProperties(ignoreUnknown = true)` en clientes.

---

## Pregunta 10 — Evitar N+1 queries en JPA

**El problema:**
```java
// ❌ MAL: 1 query para las cuentas + N queries para cada titular
List<Account> accounts = accountRepo.findAll();
accounts.forEach(a -> System.out.println(a.getHolder().getName())); // N queries extra
```

**Soluciones:**

```java
// 1. FETCH JOIN en JPQL
@Query("SELECT a FROM Account a JOIN FETCH a.holder WHERE a.status = :status")
List<Account> findActiveWithHolder(@Param("status") AccountStatus status);

// 2. EntityGraph para casos puntuales
@EntityGraph(attributePaths = {"holder", "transactions"})
List<Account> findByBranch(String branchCode);

// 3. Batch Size para colecciones lazy
@OneToMany(mappedBy = "account", fetch = FetchType.LAZY)
@BatchSize(size = 50)  // Carga 50 en un solo IN() en lugar de N queries
private List<Transaction> transactions;

// 4. Proyecciones: solo carga los campos necesarios
public interface AccountSummary {
    String getIban();
    BigDecimal getBalance();
    String getHolderName();
}
List<AccountSummary> findProjectedByBranchCode(String branchCode);
```

**Detección en CI:** Habilitar `datasource-proxy` para contar queries por request en tests de integración.

---

## El application.yml completo — dónde va cada configuración

```yaml
server:
  port: 8080

spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/payments_db
    username: ${DB_USER}
    password: ${DB_PASSWORD}
  jpa:
    hibernate:
      ddl-auto: validate
  kafka:
    bootstrap-servers: localhost:9092
  data:
    redis:
      host: localhost
      port: 6379

# Resilience4j va aquí, al mismo nivel
resilience4j:
  circuitbreaker:
    instances:
      paymentGateway:
        slidingWindowSize: 10
        failureRateThreshold: 50
        waitDurationInOpenState: 30s
  retry:
    instances:
      databaseRetry:
        maxAttempts: 3
        waitDuration: 500ms
        enableExponentialBackoff: true
        exponentialBackoffMultiplier: 2

management:
  health:
    circuitbreakers:
      enabled: true
  endpoints:
    web:
      exposure:
        include: health, metrics, prometheus
```


---

# 🎯 Preguntas típicas para un Mid (4 años) — Java & Spring Boot

> Estas son las preguntas que MÁS se repiten en entrevistas para perfiles de 4 años.
> Un junior sabe la teoría. A ti te preguntarán **por qué** y **cuándo**, no solo **qué**.

---

## ☕ JAVA CORE

---

### "¿Qué diferencia hay entre `==` y `.equals()`?"

```java
String a = new String("hola");
String b = new String("hola");

a == b          // false → compara referencias (¿son el mismo objeto en memoria?)
a.equals(b)     // true  → compara el contenido

// La trampa:
String c = "hola";
String d = "hola";
c == d          // true → Java reutiliza literales del String Pool
```

> Respuesta clave: `==` compara punteros de memoria. `.equals()` compara valor lógico.
> En Spring con entidades JPA, nunca uses `==` para comparar entidades: usa `.equals()` sobreescrito con el ID.

---

### "¿Qué es `Optional` y para qué sirve?"

```java
// ❌ Sin Optional — riesgo de NullPointerException
User user = userRepo.findById(id);  // puede devolver null
System.out.println(user.getName()); // NPE si user es null

// ✅ Con Optional — el compilador te obliga a manejar el caso vacío
Optional<User> userOpt = userRepo.findById(id);

// Forma 1 — si no existe, excepción con mensaje claro
User user = userOpt.orElseThrow(() -> new UserNotFoundException(id));

// Forma 2 — si no existe, valor por defecto
User user = userOpt.orElse(User.anonymous());

// Forma 3 — solo ejecutar si existe
userOpt.ifPresent(u -> emailService.send(u.getEmail()));

// Forma 4 — transformar si existe
String name = userOpt.map(User::getName).orElse("Desconocido");
```

> En Spring Data: `findById()` devuelve `Optional<T>` exactamente por esto.

---

### "¿Qué son los Streams en Java? Dame un ejemplo real"

```java
// Streams = procesar colecciones de forma declarativa (sin bucles manuales)
// Son LAZY: no se ejecutan hasta que hay una operación terminal

List<Payment> payments = paymentRepo.findAll();

// Ejemplo real: pagos de más de 1000€ en EUR, ordenados, agrupados por estado
Map<String, List<BigDecimal>> result = payments.stream()
    .filter(p -> p.getCurrency().equals("EUR"))              // filtrar
    .filter(p -> p.getAmount().compareTo(BigDecimal.valueOf(1000)) > 0)
    .sorted(Comparator.comparing(Payment::getCreatedAt).reversed())  // ordenar
    .collect(Collectors.groupingBy(
        Payment::getStatus,                                  // agrupar por status
        Collectors.mapping(Payment::getAmount, Collectors.toList())  // extraer amounts
    ));

// Suma total
BigDecimal total = payments.stream()
    .map(Payment::getAmount)
    .reduce(BigDecimal.ZERO, BigDecimal::add);
```

### "¿Qué diferencia hay entre `HashMap`, `LinkedHashMap` y `TreeMap`?"

```
HashMap:        Orden NO garantizado. O(1) para get/put. El más rápido.
                Usa cuando no te importa el orden.

LinkedHashMap:  Mantiene el orden de INSERCIÓN. O(1) para get/put.
                Usa cuando necesitas iterar en el orden que insertaste.

TreeMap:        Mantiene orden NATURAL (alfabético, numérico) o Comparator.
                O(log n) para get/put. Más lento pero ordenado.
                Usa cuando necesitas iterar ordenado por clave.

// Ejemplo real en banca:
TreeMap<LocalDate, BigDecimal> dailyBalances = new TreeMap<>();
// Al iterar, las fechas salen en orden cronológico automáticamente ✅
```

---

### "¿Cuál es la diferencia entre `List` y `Set`?"

```
List:   Ordenado (por inserción o por índice), permite duplicados, acceso por índice (ArrayList), buena para mantener secuencias y posiciones.
        Ejemplos: ArrayList (acceso aleatorio O(1)), LinkedList (inserciones/remociones O(1) en extremos, acceso O(n)).

Set:    NO permite duplicados (según equals/hashCode). No garantiza orden a menos que uses implementaciones concretas:
        - HashSet: sin orden, operaciones add/contains/remove O(1) amortizado.
        - LinkedHashSet: mantiene orden de inserción.
        - TreeSet: ordenado según Comparable o Comparator, operaciones O(log n).

Cuándo usar:
- Usa List cuando el orden y/o duplicados importan (ej. historial de transacciones, paginación, respuesta JSON con orden esperado).
- Usa Set cuando necesitas garantizar unicidad (ej. IDs únicos, colecciones de roles o permisos donde cada elemento debe ser único).

Ejemplo práctico — eliminar duplicados y conservar orden:
```java
List<String> withDupes = List.of("EUR", "USD", "EUR", "GBP");
List<String> uniqueOrdered = new ArrayList<>(new LinkedHashSet<>(withDupes));
// Resultado: [EUR, USD, GBP]
```

Notas de entrevista:
- En entidades JPA suele preferirse `Set` para relaciones `@OneToMany` cuando la unicidad lógica es importante, pero `List` es útil si el orden importa (y entonces se persiste un índice o columna de orden).
- Asegúrate de implementar correctamente `equals()` y `hashCode()` en clases cuyo objeto vas a guardar en un `Set`.
```


### "¿Qué es la diferencia entre `checked` y `unchecked` exceptions?"

```java
// Checked: el compilador te OBLIGA a manejarla (try/catch o throws)
// → representan errores recuperables que el llamante puede manejar
public void readFile(String path) throws IOException { ... }

// Unchecked (extienden RuntimeException): no obliga a capturarlas
// → representan bugs de programación (NPE, IllegalArgument...)
throw new IllegalArgumentException("El IBAN no puede ser null");
throw new PaymentNotFoundException("pay_123");  // típica excepción de dominio

// En Spring Boot:
// → Siempre usa unchecked exceptions en tu dominio
// → Spring hace rollback automático SOLO con unchecked exceptions por defecto
@Transactional  // rollback automático si lanza RuntimeException
public void processPayment() {
    throw new InsufficientFundsException("...");  // extiende RuntimeException ✅
}
```

---


### "¿Qué es un `FunctionalInterface`? ¿Para qué sirven las lambdas?"

```java
// Una interfaz con UN SOLO método abstracto → se puede usar con lambda
@FunctionalInterface
public interface PaymentValidator {
    boolean validate(Payment payment);
}

// Sin lambda (forma antigua):
PaymentValidator v = new PaymentValidator() {
    public boolean validate(Payment p) { return p.getAmount().compareTo(BigDecimal.ZERO) > 0; }
};

// Con lambda (forma moderna):
PaymentValidator v = payment -> payment.getAmount().compareTo(BigDecimal.ZERO) > 0;

// Los más usados de Java (ya vienen incluidos):
Predicate<Payment>    filter   = p -> p.getStatus().equals("PENDING");
Function<Payment,String> mapper = p -> p.getId().toString();
Consumer<Payment>     action   = p -> log.info("Processing {}", p.getId());
Supplier<Payment>     factory  = () -> new Payment();
```

---


### "Explícame `synchronized`, `volatile` y `AtomicInteger`"

```java
// ¿Cuándo importa? Cuando varios hilos acceden a la misma variable

// volatile: garantiza visibilidad (todos los hilos ven el último valor)
// NO garantiza atomicidad
private volatile boolean isRunning = true;  // flag de parada para hilos

// synchronized: garantiza que solo UN hilo ejecuta ese bloque a la vez
// Más lento (lock de monitor)
public synchronized void increment() {
    counter++;  // read + increment + write son atómicos ahora
}

// AtomicInteger: la forma correcta y rápida para contadores concurrentes
// Usa CAS (Compare-And-Swap) a nivel CPU — sin locks
private final AtomicInteger processedCount = new AtomicInteger(0);
processedCount.incrementAndGet();         // atómico, thread-safe, rápido
processedCount.compareAndSet(expected, newValue);  // actualiza solo si el valor es el esperado

// En Spring Boot esto lo ves en métricas de Micrometer, counters de Kafka, etc.
```

---

### "¿Qué es `record` en Java? (Java 16+)"

```java
// record = clase inmutable de datos con menos boilerplate
// genera automáticamente: constructor, getters, equals, hashCode, toString

// ❌ Antes — 40 líneas de boilerplate
public class PaymentDto {
    private final String id;
    private final BigDecimal amount;
    // constructor, getters, equals, hashCode, toString...
}

// ✅ Con record — 1 línea
public record PaymentDto(String id, BigDecimal amount, String currency) { }

// Uso:
PaymentDto dto = new PaymentDto("pay_1", BigDecimal.TEN, "EUR");
dto.id();       // getter (sin get prefix)
dto.amount();

// Perfecto para DTOs de request/response en Spring Boot:
public record CreatePaymentRequest(
    @NotNull BigDecimal amount,
    @NotBlank String currency,
    @NotBlank String debtorIban
) { }
```

---

## 🌱 SPRING BOOT

---

### "¿Qué hace `@SpringBootApplication`? ¿Qué anotaciones agrupa?"

```java
@SpringBootApplication  // equivale a las tres de abajo juntas:
  // @SpringBootConfiguration  → marca esta clase como fuente de @Bean
  // @EnableAutoConfiguration  → activa la "magia" de Spring Boot (lee el classpath
  //                             y configura automáticamente lo que encuentra:
  //                             si hay H2 → configura DataSource,
  //                             si hay Kafka → configura KafkaTemplate, etc.)
  // @ComponentScan            → escanea los @Component/@Service/@Repository
  //                             del paquete actual y sus subpaquetes
public class PaymentServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
```

---

### "¿Qué diferencia hay entre `@Component`, `@Service`, `@Repository` y `@Controller`?"

```
Todas son @Component — Spring las registra como beans.
La diferencia es SEMÁNTICA (explican la intención) y en casos puntuales técnica:

@Component     → bean genérico (utilidades, helpers)
@Service       → lógica de negocio
@Repository    → acceso a datos + Spring convierte las excepciones de BD
                 en DataAccessException automáticamente
@Controller    → maneja peticiones HTTP, devuelve vistas
@RestController → @Controller + @ResponseBody (devuelve JSON directamente)
```

---

### "¿Cuáles son los scopes de un bean en Spring?"

```
singleton  (por defecto) → UNA sola instancia compartida por toda la app
                           → la gran mayoría de tus beans: services, repos...

prototype  → nueva instancia CADA VEZ que se inyecta
             → raro, para objetos con estado mutable que no deben compartirse

request    → una instancia por HTTP request (solo en web)
session    → una instancia por HTTP session (solo en web)

// Problema clásico en entrevista:
// ¿Qué pasa si inyectas un bean prototype en un bean singleton?
// → El singleton se crea UNA VEZ, así que el prototype también
//   se inyecta UNA VEZ → pierde su comportamiento prototype
// Solución: inyectar ApplicationContext y llamar getBean() cada vez
//           o usar @Lookup
```

---

### "¿Cómo funciona Spring Security con JWT? Explícame el flujo"

```
1. El usuario hace POST /auth/login con usuario y contraseña
2. Spring Security autentica con UserDetailsService
3. Si OK → el servidor genera un JWT firmado (con una clave secreta)
   y lo devuelve al cliente

4. El cliente guarda el JWT y lo envía en cada petición:
   Authorization: Bearer eyJhbGci...

5. Spring Security tiene un filtro (OncePerRequestFilter) que:
   a. Extrae el token del header
   b. Verifica la firma
   c. Comprueba que no ha expirado
   d. Carga el SecurityContext con el usuario y sus roles

6. El endpoint ve al usuario autenticado y sus permisos:
   @PreAuthorize("hasRole('PAYMENT_ADMIN')")
```

```java
// El filtro de JWT en Spring Security
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest req,
                                    HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(req, res);
            return;
        }

        String token = header.substring(7);
        if (jwtService.isValid(token)) {
            String username = jwtService.extractUsername(token);
            UserDetails user = userDetailsService.loadUserByUsername(username);
            UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(auth);
        }

        chain.doFilter(req, res);
    }
}
```

---

### "¿Qué es un `Bean` en Spring? ¿Cómo se crea uno?"

```java
// Forma 1 — Anotaciones de estereotipo (la más habitual)
@Service
public class PaymentService { }   // Spring lo detecta con @ComponentScan

// Forma 2 — @Bean en una clase @Configuration (para librerías externas o config compleja)
@Configuration
public class AppConfig {

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }

    @Bean
    @Profile("prod")   // solo en producción
    public PaymentGateway stripeGateway() {
        return new StripeGatewayAdapter(stripeApiKey);
    }

    @Bean
    @Profile("dev")    // en dev, un mock
    public PaymentGateway mockGateway() {
        return new MockPaymentGateway();
    }
}
```

---

### "¿Cómo se usa `RestClient` en Spring?"

`RestClient` es la alternativa moderna a `RestTemplate` en Spring 6 / Spring Boot 3.
Se usa para hacer llamadas HTTP síncronas de forma más limpia y fluida.

**Idea rápida del flujo:**
1. Configuras un `RestClient` como bean.
2. Llamas a otro microservicio o API externa con `get()`, `post()`, etc.
3. Lees la respuesta con `retrieve().body(...)`.
4. Expones esa información en tu propio endpoint.

```java
@Configuration
public class HttpClientConfig {

    @Bean
    public RestClient restClient(RestClient.Builder builder) {
        return builder
            .baseUrl("https://api.example.com")
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .build();
    }
}
```

```java
// DTO de respuesta
public record CustomerDto(Long id, String name, String email) { }

@Service
public class CustomerClient {

    private final RestClient restClient;

    public CustomerClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public CustomerDto getCustomerById(Long id) {
        return restClient.get()
            .uri("/customers/{id}", id)
            .retrieve()
            .body(CustomerDto.class);
    }
}
```

```java
@RestController
@RequestMapping("/v1/internal/customers")
public class CustomerController {

    private final CustomerClient customerClient;

    public CustomerController(CustomerClient customerClient) {
        this.customerClient = customerClient;
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerDto> getCustomer(@PathVariable Long id) {
        return ResponseEntity.ok(customerClient.getCustomerById(id));
    }
}
```

**Ejemplo de uso real:**
- Tu servicio de `orders` llama al servicio de `customers` con `RestClient`.
- Si el cliente remoto devuelve `404`, puedes mapearlo a una excepción de negocio.
- Si la respuesta es correcta, tu endpoint devuelve los datos sin necesidad de duplicar lógica.

**Manejo básico de errores:**
```java
public CustomerDto getCustomerById(Long id) {
    try {
        return restClient.get()
            .uri("/customers/{id}", id)
            .retrieve()
            .body(CustomerDto.class);
    } catch (RestClientResponseException ex) {
        throw new CustomerNotFoundException("No existe el cliente " + id, ex);
    }
}
```

**Cuándo usarlo:**
- Cuando necesitas llamadas HTTP síncronas sencillas.
- Cuando vienes de `RestTemplate` y quieres algo más moderno.
- Cuando no necesitas un flujo reactivo completo como `WebClient`.

**Resumen de entrevista:**
- `RestClient` = cliente HTTP moderno, síncrono, más limpio que `RestTemplate`.
- `WebClient` = opción reactiva/no bloqueante.
- `RestTemplate` = legado, aún funciona, pero está desaconsejado para código nuevo.

---

### "¿Qué es AOP (Aspect-Oriented Programming) en Spring? ¿Dónde lo has visto?"

AOP = ejecutar código transversal (logging, auditoría, seguridad, métricas) **SIN modificar la lógica de negocio**.
Spring lo usa internamente en: `@Transactional`, `@Cacheable`, `@Retryable`, `@Async`, `@PreAuthorize`.

---

#### 🏷️ Las anotaciones de AOP — qué hace cada una

```
@Aspect          → marca la clase como un "aspecto" (contenedor de advice)
@Component       → necesario para que Spring lo detecte y lo registre como bean

@Before          → se ejecuta ANTES del método
@After           → se ejecuta SIEMPRE después (tanto si termina bien como si lanza excepción)
@AfterReturning  → se ejecuta solo si el método termina SIN excepción (puedes ver el resultado)
@AfterThrowing   → se ejecuta solo si el método lanza una excepción (puedes ver la excepción)
@Around          → envuelve el método completamente: decides TÚ cuándo se ejecuta y qué devuelve
                   es el más potente y el más usado
```

```java
@Aspect
@Component
public class BankingAspect {

    // ─── @Before ─────────────────────────────────────────────────────────────
    // Se ejecuta ANTES de que el método corra
    // Útil para: validaciones previas, logging de entrada, auditoría de acceso
    @Before("execution(* com.bank.payment..*Service.*(..))")
    public void logMethodEntry(JoinPoint jp) {
        log.info("→ Llamando a: {}.{}()",
            jp.getTarget().getClass().getSimpleName(),
            jp.getSignature().getName());
    }

    // ─── @After ──────────────────────────────────────────────────────────────
    // Se ejecuta SIEMPRE después, haya excepción o no
    // Útil para: liberar recursos, limpiar contexto (como finally en try/catch)
    @After("execution(* com.bank.payment..*Service.*(..))")
    public void logMethodExit(JoinPoint jp) {
        log.info("← Saliendo de: {}", jp.getSignature().getName());
    }

    // ─── @AfterReturning ─────────────────────────────────────────────────────
    // Se ejecuta solo cuando el método termina SIN excepción
    // Útil para: auditoría de operaciones exitosas, métricas de éxito
    // "returning" = nombre de la variable donde Spring mete el valor devuelto
    @AfterReturning(
        pointcut = "execution(* com.bank.payment.PaymentService.processPayment(..))",
        returning = "result"
    )
    public void auditSuccessfulPayment(JoinPoint jp, Object result) {
        Payment payment = (Payment) result;
        auditRepo.save(new AuditLog("PAYMENT_SUCCESS", payment.getId()));
    }

    // ─── @AfterThrowing ──────────────────────────────────────────────────────
    // Se ejecuta solo cuando el método lanza una excepción
    // Útil para: alertas, logging de errores con contexto, métricas de fallo
    // "throwing" = nombre de la variable donde Spring mete la excepción
    @AfterThrowing(
        pointcut = "execution(* com.bank.payment..*Service.*(..))",
        throwing = "ex"
    )
    public void handleServiceException(JoinPoint jp, Exception ex) {
        log.error("❌ Error en {}.{}(): {}",
            jp.getTarget().getClass().getSimpleName(),
            jp.getSignature().getName(),
            ex.getMessage());
        alertingService.notify("Service error", ex);
    }

    // ─── @Around ─────────────────────────────────────────────────────────────
    // Envuelve el método: puedes ejecutar código ANTES y DESPUÉS
    // Decides TÚ si el método se ejecuta o no (pjp.proceed())
    // Puedes modificar los argumentos de entrada o el valor devuelto
    // Útil para: medir tiempo, reintentos, caching manual, circuit breaker
    @Around("@annotation(com.bank.annotation.Monitored)")
    public Object measureExecutionTime(ProceedingJoinPoint pjp) throws Throwable {
        long start = System.currentTimeMillis();
        try {
            Object result = pjp.proceed();   // ← ejecuta el método original
            long elapsed = System.currentTimeMillis() - start;
            log.info("✅ {}() tardó {}ms", pjp.getSignature().getName(), elapsed);
            return result;
        } catch (Exception ex) {
            long elapsed = System.currentTimeMillis() - start;
            log.error("❌ {}() falló a los {}ms", pjp.getSignature().getName(), elapsed);
            throw ex;                         // ← re-lanza para no ocultar el error
        }
    }
}
```

---

#### 🎯 Los Pointcuts — cómo le dices a qué métodos aplicarse

El pointcut es la **expresión que filtra** a qué métodos se aplica el advice. Hay varios tipos:

```java
// ── execution() ─────────────────────────────────────────────────────────────
// El más usado. Filtra por firma del método.
// Sintaxis: execution([modificador] tipo-retorno [clase.]método(parámetros))

// Todos los métodos de todos los @Service del paquete payment:
@Around("execution(* com.bank.payment..*Service.*(..))")
//                 ↑           ↑↑         ↑    ↑↑↑
//            cualquier    paquete y    any    cualquier
//            retorno      subpaquetes  clase  arg

// Solo métodos públicos que devuelvan Payment:
@Before("execution(public com.bank.model.Payment *(..))")

// Solo el método processPayment con un solo argumento PaymentRequest:
@Before("execution(* processPayment(com.bank.dto.PaymentRequest))")

// ── @annotation() ───────────────────────────────────────────────────────────
// Se aplica a métodos que tengan UNA ANOTACIÓN CONCRETA
// ← LA MÁS LIMPIA Y RECOMENDADA para funcionalidad opt-in

// Primero defines tu anotación:
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Monitored { }

// Luego el pointcut la referencia:
@Around("@annotation(com.bank.annotation.Monitored)")

// Uso en cualquier método de cualquier clase:
@Monitored
public Payment processPayment(PaymentRequest req) { ... }

// ── within() ────────────────────────────────────────────────────────────────
// Se aplica a TODOS los métodos de una clase o paquete
// Más amplio que execution(): no especifica firma, solo dónde está el método

@Before("within(com.bank.payment.*)")         // todos los métodos del paquete payment
@Before("within(com.bank.payment..*)")        // también subpaquetes (..)
@Before("within(@org.springframework.stereotype.Service *)")  // todos los @Service

// ── @within() ───────────────────────────────────────────────────────────────
// Se aplica a clases que tienen UNA ANOTACIÓN CONCRETA (a nivel de clase)
// Diferencia con @annotation: @within mira la anotación de la CLASE,
//                              @annotation mira la anotación del MÉTODO

@Before("@within(com.bank.annotation.Audited)")   // todas las clases con @Audited
// Uso:
@Audited                                           // anotación en la clase
@Service
public class PaymentService { ... }                // todos sus métodos quedan cubiertos

// ── bean() ──────────────────────────────────────────────────────────────────
// Se aplica a métodos de un bean concreto por su NOMBRE en el contexto Spring
// Útil cuando no puedes modificar la clase pero sí sabes el nombre del bean

@Before("bean(paymentService)")                    // solo el bean llamado "paymentService"
@Before("bean(*Service)")                          // todos los beans cuyo nombre termina en Service

// ── args() ──────────────────────────────────────────────────────────────────
// Filtra por el TIPO DE LOS ARGUMENTOS del método
// Menos usado, pero útil para interceptar todos los métodos que reciban cierto tipo

@Before("args(com.bank.dto.PaymentRequest)")       // métodos con PaymentRequest como arg
```

---

#### 📌 Cuándo usar cada pointcut — regla práctica

```
execution()      → cuando sabes exactamente QUÉ MÉTODOS interceptar (control fino)
@annotation()    → cuando quieres que el desarrollador "opte por" la funcionalidad
                   Es el más limpio: solo los métodos con @MiAnotacion se ven afectados
within()         → cuando quieres cubrir TODO un paquete o capa sin excepciones
@within()        → cuando quieres cubrir todas las clases con una anotación a nivel clase
bean()           → cuando trabajas con beans de terceros que no puedes anotar
```

---

#### 🔗 Combinar pointcuts con &&, ||, !

```java
@Aspect
@Component
public class AuditAspect {

    // Solo métodos públicos de @Service que NO sean getters/finders
    @Pointcut("within(@org.springframework.stereotype.Service *)" +
              " && execution(public *(..))" +
              " && !execution(* find*(..))" +
              " && !execution(* get*(..))")
    public void writeOperations() { }      // ← pointcut con nombre, reutilizable

    @Around("writeOperations()")           // referencia al pointcut de arriba
    public Object auditWrite(ProceedingJoinPoint pjp) throws Throwable {
        Object result = pjp.proceed();
        auditService.record(pjp.getSignature().getName(), pjp.getArgs());
        return result;
    }
}
```

---

#### 💡 Ejemplo completo real — Auditoría automática en banca

```java
// 1. Define la anotación
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Auditable {
    String action();   // "PAYMENT_CREATE", "ACCOUNT_DEBIT"...
}

// 2. El aspecto
@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private final AuditRepository auditRepo;

    @Around("@annotation(auditable)")   // Spring inyecta la anotación del método aquí
    public Object audit(ProceedingJoinPoint pjp, Auditable auditable) throws Throwable {

        String userId = SecurityContextHolder.getContext()
            .getAuthentication().getName();

        try {
            Object result = pjp.proceed();
            // Solo llega aquí si no hubo excepción
            auditRepo.save(AuditLog.builder()
                .action(auditable.action())
                .userId(userId)
                .status("SUCCESS")
                .timestamp(Instant.now())
                .build());
            return result;

        } catch (Exception ex) {
            auditRepo.save(AuditLog.builder()
                .action(auditable.action())
                .userId(userId)
                .status("FAILED")
                .errorMessage(ex.getMessage())
                .timestamp(Instant.now())
                .build());
            throw ex;
        }
    }
}

// 3. Uso — limpio, sin código de auditoría en la lógica de negocio
@Service
public class PaymentService {

    @Auditable(action = "PAYMENT_CREATE")    // ← una sola línea
    public Payment createPayment(PaymentRequest req) {
        // aquí solo lógica de negocio, sin código de auditoría
        return paymentRepo.save(Payment.from(req));
    }

    @Auditable(action = "ACCOUNT_DEBIT")
    public void debitAccount(String iban, BigDecimal amount) {
        // ...
    }
}
```

> `@Transactional` **es AOP** por debajo: Spring crea un proxy alrededor de tu clase y envuelve cada llamada con begin/commit/rollback. Cuando llamas `paymentService.createPayment()`, en realidad estás llamando al **proxy** de Spring, que ejecuta el advice antes/después del método real.

---

### "¿Qué es `@Cacheable` y cuándo lo usarías?"

```java
// Cachea el resultado de un método. Si se llama con los mismos parámetros
// → devuelve el resultado cacheado sin ejecutar el método

@Service
public class ExchangeRateService {

    @Cacheable(value = "exchangeRates", key = "#currency")
    public BigDecimal getRate(String currency) {
        return externalApiClient.fetchRate(currency);  // llamada HTTP costosa
        // La segunda vez que se llama con "USD" → devuelve directo de caché
    }

    @CacheEvict(value = "exchangeRates", allEntries = true)
    @Scheduled(fixedRate = 300_000)  // cada 5 minutos limpia la caché
    public void evictCache() { }
}
```

```yaml
# application.yml — usando Redis como caché
spring:
  cache:
    type: redis
  data:
    redis:
      host: localhost
      port: 6379
```

> En banca: tipos de cambio, tarifas de comisiones, datos de configuración de productos → perfectos para caché. Saldos de cuentas → NO (deben ser siempre frescos).

---

### "¿Qué hace `@Async`? ¿Qué hay que tener en cuenta?"

```java
// Ejecuta el método en un hilo separado (no bloquea al llamante)

@Configuration
@EnableAsync
public class AsyncConfig {
    @Bean
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(20);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("async-banking-");
        return executor;
    }
}

@Service
public class NotificationService {

    @Async   // el llamante recibe el control inmediatamente
    public CompletableFuture<Void> sendEmail(String to, String subject) {
        emailClient.send(to, subject);   // puede tardar 2s, no bloquea al llamante
        return CompletableFuture.completedFuture(null);
    }
}

// ⚠️ Trampa de entrevista: @Async NO funciona si llamas al método
// desde el MISMO bean (self-invocation). Spring no puede interceptar
// la llamada interna porque bypasea el proxy.
// Solución: inyectar el propio bean o mover el método a otro @Service
```

---

### "¿Qué es `@ControllerAdvice`? ¿Cómo manejas excepciones globalmente?"

```java
// Sin @ControllerAdvice: cada controlador maneja sus propias excepciones → código duplicado
// Con @ControllerAdvice: un único lugar para TODAS las excepciones de la app

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(PaymentNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ProblemDetail handleNotFound(PaymentNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        // ProblemDetail = estándar RFC 7807 → respuesta JSON estructurada
    }

    @ExceptionHandler(InsufficientFundsException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ProblemDetail handleInsufficientFunds(InsufficientFundsException ex) {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.UNPROCESSABLE_ENTITY);
        problem.setTitle("Fondos insuficientes");
        problem.setDetail(ex.getMessage());
        problem.setProperty("accountId", ex.getAccountId());
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        List<String> errors = ex.getBindingResult().getFieldErrors()
            .stream()
            .map(e -> e.getField() + ": " + e.getDefaultMessage())
            .toList();
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setProperty("errors", errors);
        return problem;
    }
}
```

---

### "¿Qué es la diferencia entre `@RestController` y `@Controller`?"

```
@Controller        → devuelve el NOMBRE de una vista (HTML con Thymeleaf, etc.)
                     return "payments/list";  ← busca templates/payments/list.html

@RestController    → equivale a @Controller + @ResponseBody en TODOS los métodos
                     devuelve el objeto directamente serializado como JSON
                     return payments;  ← serializa a [{...},{...}]

En microservicios siempre usarás @RestController.
@Controller es para aplicaciones web tradicionales con SSR (Server-Side Rendering).
```

---

### "¿Cómo validas los datos de entrada en Spring Boot?"

```java
// 1. Anotaciones de validación en el DTO (Bean Validation / Jakarta Validation)
public record CreatePaymentRequest(
    @NotNull(message = "El importe es obligatorio")
    @DecimalMin(value = "0.01", message = "El importe mínimo es 0.01")
    @DecimalMax(value = "999999.99", message = "El importe máximo es 999.999,99")
    BigDecimal amount,

    @NotBlank(message = "La moneda es obligatoria")
    @Size(min = 3, max = 3, message = "Debe ser un código ISO 4217: EUR, USD...")
    String currency,

    @NotBlank
    @Pattern(regexp = "^ES\\d{22}$", message = "IBAN español inválido")
    String debtorIban
) { }

// 2. Activar validación en el controlador con @Valid
@PostMapping("/v1/payments")
public ResponseEntity<Payment> create(@Valid @RequestBody CreatePaymentRequest request) {
    // Si la validación falla → Spring lanza MethodArgumentNotValidException automáticamente
    // → @ControllerAdvice la captura y devuelve 400 con detalle de errores
}
```

---

### "¿Qué es el patrón Builder y cuándo lo usas?"

```java
// Sin Builder: constructor con 8 parámetros → ilegible y propenso a errores
new Payment(id, amount, currency, status, debtorIban, creditorIban, createdAt, metadata);
// ¿El tercer parámetro era currency o status? → error difícil de detectar

// Con Builder (Lombok @Builder): claro y flexible
Payment payment = Payment.builder()
    .id(UUID.randomUUID().toString())
    .amount(BigDecimal.valueOf(500))
    .currency("EUR")
    .status(PaymentStatus.PENDING)
    .debtorIban("ES91...")
    .creditorIban("DE89...")
    .createdAt(Instant.now())
    .build();

// Con Lombok:
@Builder
@Getter
@Entity
public class Payment {
    private String id;
    private BigDecimal amount;
    // ...
}
```

---

## 📌 Resumen — Las preguntas que más se repiten en Mid (4 años)

| Pregunta | Lo que quieren ver |
|---|---|
| `==` vs `.equals()` | Que entiendes memoria y referencias |
| Streams | Que escribes código moderno y funcional |
| Checked vs Unchecked | Que diseñas bien el manejo de errores |
| `@Transactional` propagation | Que entiendes transacciones de verdad |
| Spring Security + JWT | Que has implementado autenticación real |
| `@Async` trampa self-invocation | Que conoces los límites de los proxies de Spring |
| `@ControllerAdvice` | Que tienes criterio para estructurar una API |
| AOP | Que entiendes cómo funciona Spring por dentro |
| Bean scopes | Que entiendes el ciclo de vida de los objetos |
| N+1 en JPA | Que has sufrido problemas de rendimiento reales |

