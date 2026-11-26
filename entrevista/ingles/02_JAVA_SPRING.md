# ☕ Java & Spring Boot

> [← Back to index](./README.md)

---

## Question 6 — `@Transactional(propagation = REQUIRES_NEW)` vs `REQUIRED`

| | `REQUIRED` (default) | `REQUIRES_NEW` |
|---|---|---|
| If there's an active transaction | Joins it | Suspends it and opens a new one |
| Commit/Rollback | Shares the fate of the parent transaction | Independent |
| Use case | Operations within the same unit of work | When something needs to persist even if the parent fails |

**Concrete banking use case — Auditing failed attempts:**

```java
@Service
public class PaymentService {

    @Transactional  // REQUIRED: if it fails, rolls back EVERYTHING, including the audit log
    public void processPayment(PaymentRequest req) {
        validateFunds(req);          // Can throw InsufficientFundsException
        debitAccount(req);
        auditService.logAttempt(req, "SUCCESS");  // ⚠️ Gets undone if there's a rollback
    }
}

@Service
public class AuditService {

    @Transactional(propagation = Propagation.REQUIRES_NEW)  // ✅ Its own transaction
    public void logAttempt(PaymentRequest req, String status) {
        // This INSERT persists EVEN IF the payment fails and rolls back
        auditRepo.save(new AuditLog(req.getId(), status, Instant.now()));
    }
}
```

> In banking, audit logs **must always persist** even if the business operation fails. With `REQUIRES_NEW` the audit log has its own transaction → it survives the payment's rollback.

---

## Question 7 — Managing sensitive configuration in distributed Spring Boot

**Layered strategy:**

```
Local development   → application.properties (no real secrets)
CI/CD pipeline       → Injected environment variables (GitHub Actions secrets)
Pre-prod / Prod      → HashiCorp Vault + Spring Cloud Config
```

**Spring Cloud Config + Vault:**

```yaml
# bootstrap.yml
spring:
  cloud:
    vault:
      uri: https://vault.internal.bank.com
      authentication: KUBERNETES     # In K8s it uses the ServiceAccount token
      kv:
        enabled: true
        backend: secret
        default-context: payment-service
  config:
    import: vault://
```

```java
// Vault properties are injected the same way as any @Value
@Value("${db.password}")
private String dbPassword;
```

**Best practices:**
- **Automatic rotation**: Vault renews dynamic tokens without restarting the app.
- **Never in Git**: pre-commit hooks with `detect-secrets`.
- **Secrets in K8s**: the `ExternalSecrets Operator` syncs Vault → Kubernetes Secrets.

---

## Question 8 — Spring WebFlux vs Spring MVC

**Spring MVC (blocking):**
```
Request → Thread pool thread (Tomcat, ~200 threads) → Thread blocked waiting on DB/API
```
- 200 threads = maximum 200 concurrent requests waiting.

**Spring WebFlux (non-blocking):**
```
Request → Event Loop (Netty, few threads = number of CPUs) → Subscribes without blocking
```
- A handful of threads serve thousands of concurrent requests.

**When to use WebFlux in banking?**

```java
// Global position query: aggregates 5 services in PARALLEL
@GetMapping("/v1/accounts/{id}/position")
public Mono<GlobalPosition> getPosition(@PathVariable String id) {
    return Mono.zip(
        accountClient.getBalance(id),
        loansClient.getPendingLoans(id),
        cardsClient.getActiveCards(id),
        depositsClient.getDeposits(id),
        investmentClient.getPortfolio(id)
    ).map(tuple -> GlobalPosition.from(tuple));
    // Total time ≈ max(individual latency), NOT the sum of all of them
}
```

> I'd choose **WebFlux** for query services with lots of parallel I/O calls.
> I'd choose **MVC** for services with complex logic, JPA transactions, and teams without reactive experience.

---

## Question 9 — Versioning REST APIs with production consumers

```
Option A: URI path    → /v1/payments  /v2/payments     ✅ Clearer, recommended
Option B: Header       → Accept: application/vnd.bank.v2+json
Option C: Query param  → /payments?version=2             ❌ Not REST-semantic
```

**Process for a breaking change:**
```
1. Publish /v2 alongside /v1
2. Notify with a Sunset header on /v1
3. Coexistence period: at least 3-6 months in banking
4. Monitor traffic on /v1 until it reaches 0
5. Retire /v1 with formal communication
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

**Backward compatibility rules:**
- Never remove fields from the response (only add new ones).
- Never make a field mandatory that used to be optional.
- Use `@JsonIgnoreProperties(ignoreUnknown = true)` in clients.

---

## Question 10 — Avoiding N+1 queries in JPA

**The problem:**
```java
// ❌ BAD: 1 query for the accounts + N queries for each holder
List<Account> accounts = accountRepo.findAll();
accounts.forEach(a -> System.out.println(a.getHolder().getName())); // N extra queries
```

**Solutions:**

```java
// 1. FETCH JOIN in JPQL
@Query("SELECT a FROM Account a JOIN FETCH a.holder WHERE a.status = :status")
List<Account> findActiveWithHolder(@Param("status") AccountStatus status);

// 2. EntityGraph for specific cases
@EntityGraph(attributePaths = {"holder", "transactions"})
List<Account> findByBranch(String branchCode);

// 3. Batch Size for lazy collections
@OneToMany(mappedBy = "account", fetch = FetchType.LAZY)
@BatchSize(size = 50)  // Loads 50 in a single IN() instead of N queries
private List<Transaction> transactions;

// 4. Projections: only load the fields you need
public interface AccountSummary {
    String getIban();
    BigDecimal getBalance();
    String getHolderName();
}
List<AccountSummary> findProjectedByBranchCode(String branchCode);
```

**Detection in CI:** Enable `datasource-proxy` to count queries per request in integration tests.

---

## The full application.yml — where each configuration goes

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

# Resilience4j goes here, at the same level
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

# 🎯 Typical questions for a Mid-level (4 years) — Java & Spring Boot

> These are the questions that come up the MOST in interviews for 4-year profiles.
> A junior knows the theory. You'll be asked **why** and **when**, not just **what**.

---

## ☕ JAVA CORE

---

### "What's the difference between `==` and `.equals()`?"

```java
String a = new String("hello");
String b = new String("hello");

a == b          // false → compares references (are they the same object in memory?)
a.equals(b)     // true  → compares content

// The trap:
String c = "hello";
String d = "hello";
c == d          // true → Java reuses String Pool literals
```

> Key answer: `==` compares memory pointers. `.equals()` compares logical value.
> In Spring with JPA entities, never use `==` to compare entities: use `.equals()` overridden on the ID.

---

### "What is `Optional` and what is it for?"

```java
// ❌ Without Optional — risk of NullPointerException
User user = userRepo.findById(id);  // can return null
System.out.println(user.getName()); // NPE if user is null

// ✅ With Optional — the compiler forces you to handle the empty case
Optional<User> userOpt = userRepo.findById(id);

// Form 1 — if it doesn't exist, exception with a clear message
User user = userOpt.orElseThrow(() -> new UserNotFoundException(id));

// Form 2 — if it doesn't exist, default value
User user = userOpt.orElse(User.anonymous());

// Form 3 — only run if it exists
userOpt.ifPresent(u -> emailService.send(u.getEmail()));

// Form 4 — transform if it exists
String name = userOpt.map(User::getName).orElse("Unknown");
```

> In Spring Data: `findById()` returns `Optional<T>` precisely for this reason.

---

### "What are Streams in Java? Give me a real example"

```java
// Streams = process collections declaratively (without manual loops)
// They are LAZY: nothing runs until there's a terminal operation

List<Payment> payments = paymentRepo.findAll();

// Real example: payments over €1000 in EUR, sorted, grouped by status
Map<String, List<BigDecimal>> result = payments.stream()
    .filter(p -> p.getCurrency().equals("EUR"))              // filter
    .filter(p -> p.getAmount().compareTo(BigDecimal.valueOf(1000)) > 0)
    .sorted(Comparator.comparing(Payment::getCreatedAt).reversed())  // sort
    .collect(Collectors.groupingBy(
        Payment::getStatus,                                  // group by status
        Collectors.mapping(Payment::getAmount, Collectors.toList())  // extract amounts
    ));

// Total sum
BigDecimal total = payments.stream()
    .map(Payment::getAmount)
    .reduce(BigDecimal.ZERO, BigDecimal::add);
```

---

### "What is a `FunctionalInterface`? What are lambdas for?"

```java
// An interface with a SINGLE abstract method → can be used with a lambda
@FunctionalInterface
public interface PaymentValidator {
    boolean validate(Payment payment);
}

// Without lambda (old way):
PaymentValidator v = new PaymentValidator() {
    public boolean validate(Payment p) { return p.getAmount().compareTo(BigDecimal.ZERO) > 0; }
};

// With lambda (modern way):
PaymentValidator v = payment -> payment.getAmount().compareTo(BigDecimal.ZERO) > 0;

// Java's most commonly used ones (already built in):
Predicate<Payment>    filter   = p -> p.getStatus().equals("PENDING");
Function<Payment,String> mapper = p -> p.getId().toString();
Consumer<Payment>     action   = p -> log.info("Processing {}", p.getId());
Supplier<Payment>     factory  = () -> new Payment();
```

---

### "What's the difference between `HashMap`, `LinkedHashMap` and `TreeMap`?"

```
HashMap:        Order NOT guaranteed. O(1) for get/put. The fastest.
                Use when you don't care about order.

LinkedHashMap:  Maintains INSERTION order. O(1) for get/put.
                Use when you need to iterate in the order you inserted.

TreeMap:        Maintains NATURAL order (alphabetical, numeric) or a Comparator.
                O(log n) for get/put. Slower but sorted.
                Use when you need to iterate sorted by key.

// Real example in banking:
TreeMap<LocalDate, BigDecimal> dailyBalances = new TreeMap<>();
// When iterating, dates come out in chronological order automatically ✅
```

---

### "What's the difference between `List` and `Set`?"

```
List:   Ordered (by insertion or by index), allows duplicates, index access (ArrayList), good for maintaining sequences and positions.
        Examples: ArrayList (O(1) random access), LinkedList (O(1) insert/remove at the ends, O(n) access).

Set:    Does NOT allow duplicates (based on equals/hashCode). Doesn't guarantee order unless you use a concrete implementation:
        - HashSet: no order, add/contains/remove are O(1) amortized.
        - LinkedHashSet: maintains insertion order.
        - TreeSet: sorted according to Comparable or Comparator, O(log n) operations.

When to use each:
- Use List when order and/or duplicates matter (e.g. transaction history, pagination, JSON response with expected order).
- Use Set when you need to guarantee uniqueness (e.g. unique IDs, collections of roles or permissions where each element must be unique).

Practical example — removing duplicates while preserving order:
```java
List<String> withDupes = List.of("EUR", "USD", "EUR", "GBP");
List<String> uniqueOrdered = new ArrayList<>(new LinkedHashSet<>(withDupes));
// Result: [EUR, USD, GBP]
```

Interview notes:
- In JPA entities, `Set` is usually preferred for `@OneToMany` relationships when logical uniqueness matters, but `List` is useful when order matters (in which case an index/order column is persisted).
- Make sure you correctly implement `equals()` and `hashCode()` on classes whose objects you're going to store in a `Set`.
```


### "What's the difference between `checked` and `unchecked` exceptions?"

```java
// Checked: the compiler FORCES you to handle it (try/catch or throws)
// → represent recoverable errors that the caller can handle
public void readFile(String path) throws IOException { ... }

// Unchecked (extend RuntimeException): not required to catch them
// → represent programming bugs (NPE, IllegalArgument...)
throw new IllegalArgumentException("IBAN cannot be null");
throw new PaymentNotFoundException("pay_123");  // typical domain exception

// In Spring Boot:
// → Always use unchecked exceptions in your domain
// → Spring rolls back automatically ONLY for unchecked exceptions by default
@Transactional  // automatic rollback if it throws RuntimeException
public void processPayment() {
    throw new InsufficientFundsException("...");  // extends RuntimeException ✅
}
```

---

### "Explain `synchronized`, `volatile` and `AtomicInteger` to me"

```java
// When does it matter? When several threads access the same variable

// volatile: guarantees visibility (all threads see the latest value)
// Does NOT guarantee atomicity
private volatile boolean isRunning = true;  // stop flag for threads

// synchronized: guarantees that only ONE thread executes that block at a time
// Slower (monitor lock)
public synchronized void increment() {
    counter++;  // read + increment + write are now atomic
}

// AtomicInteger: the correct and fast way for concurrent counters
// Uses CAS (Compare-And-Swap) at the CPU level — no locks
private final AtomicInteger processedCount = new AtomicInteger(0);
processedCount.incrementAndGet();         // atomic, thread-safe, fast
processedCount.compareAndSet(expected, newValue);  // updates only if the value is as expected

// In Spring Boot you see this in Micrometer metrics, Kafka counters, etc.
```

---

### "What is `record` in Java? (Java 16+)"

```java
// record = immutable data class with less boilerplate
// automatically generates: constructor, getters, equals, hashCode, toString

// ❌ Before — 40 lines of boilerplate
public class PaymentDto {
    private final String id;
    private final BigDecimal amount;
    // constructor, getters, equals, hashCode, toString...
}

// ✅ With record — 1 line
public record PaymentDto(String id, BigDecimal amount, String currency) { }

// Usage:
PaymentDto dto = new PaymentDto("pay_1", BigDecimal.TEN, "EUR");
dto.id();       // getter (no get prefix)
dto.amount();

// Perfect for request/response DTOs in Spring Boot:
public record CreatePaymentRequest(
    @NotNull BigDecimal amount,
    @NotBlank String currency,
    @NotBlank String debtorIban
) { }
```

---

## 🌱 SPRING BOOT

---

### "What does `@SpringBootApplication` do? What annotations does it group?"

```java
@SpringBootApplication  // equivalent to the three below combined:
  // @SpringBootConfiguration  → marks this class as a source of @Bean
  // @EnableAutoConfiguration  → enables Spring Boot's "magic" (reads the classpath
  //                             and automatically configures what it finds:
  //                             if H2 is present → configures a DataSource,
  //                             if Kafka is present → configures a KafkaTemplate, etc.)
  // @ComponentScan            → scans for @Component/@Service/@Repository
  //                             in the current package and its subpackages
public class PaymentServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
```

---

### "What's the difference between `@Component`, `@Service`, `@Repository` and `@Controller`?"

```
They're all @Component — Spring registers them as beans.
The difference is SEMANTIC (they explain the intent) and, in specific cases, technical:

@Component     → generic bean (utilities, helpers)
@Service       → business logic
@Repository    → data access + Spring converts DB exceptions
                 into DataAccessException automatically
@Controller    → handles HTTP requests, returns views
@RestController → @Controller + @ResponseBody (returns JSON directly)
```

---

### "What are the bean scopes in Spring?"

```
singleton  (default) → A SINGLE instance shared across the whole app
                        → the vast majority of your beans: services, repos...

prototype  → a NEW instance EVERY TIME it's injected
             → rare, for objects with mutable state that shouldn't be shared

request    → one instance per HTTP request (web only)
session    → one instance per HTTP session (web only)

// Classic interview problem:
// What happens if you inject a prototype bean into a singleton bean?
// → The singleton is created ONCE, so the prototype is also
//   injected ONCE → it loses its prototype behavior
// Solution: inject ApplicationContext and call getBean() each time
//           or use @Lookup
```

---

### "How does Spring Security work with JWT? Walk me through the flow"

```
1. The user does POST /auth/login with username and password
2. Spring Security authenticates via UserDetailsService
3. If OK → the server generates a signed JWT (with a secret key)
   and returns it to the client

4. The client stores the JWT and sends it on every request:
   Authorization: Bearer eyJhbGci...

5. Spring Security has a filter (OncePerRequestFilter) that:
   a. Extracts the token from the header
   b. Verifies the signature
   c. Checks it hasn't expired
   d. Loads the SecurityContext with the user and their roles

6. The endpoint sees the authenticated user and their permissions:
   @PreAuthorize("hasRole('PAYMENT_ADMIN')")
```

```java
// The JWT filter in Spring Security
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

### "What is a `Bean` in Spring? How do you create one?"

```java
// Form 1 — Stereotype annotations (the most common)
@Service
public class PaymentService { }   // Spring detects it via @ComponentScan

// Form 2 — @Bean in a @Configuration class (for external libraries or complex config)
@Configuration
public class AppConfig {

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }

    @Bean
    @Profile("prod")   // production only
    public PaymentGateway stripeGateway() {
        return new StripeGatewayAdapter(stripeApiKey);
    }

    @Bean
    @Profile("dev")    // in dev, a mock
    public PaymentGateway mockGateway() {
        return new MockPaymentGateway();
    }
}
```

---

### "How is `RestClient` used in Spring?"

`RestClient` is the modern alternative to `RestTemplate` in Spring 6 / Spring Boot 3.
It's used to make synchronous HTTP calls in a cleaner, more fluent way.

**Quick flow overview:**
1. Configure a `RestClient` as a bean.
2. Call another microservice or external API with `get()`, `post()`, etc.
3. Read the response with `retrieve().body(...)`.
4. Expose that information in your own endpoint.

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
// Response DTO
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

**Real usage example:**
- Your `orders` service calls the `customers` service with `RestClient`.
- If the remote client returns `404`, you can map it to a business exception.
- If the response is correct, your endpoint returns the data without duplicating logic.

**Basic error handling:**
```java
public CustomerDto getCustomerById(Long id) {
    try {
        return restClient.get()
            .uri("/customers/{id}", id)
            .retrieve()
            .body(CustomerDto.class);
    } catch (RestClientResponseException ex) {
        throw new CustomerNotFoundException("Customer " + id + " does not exist", ex);
    }
}
```

**When to use it:**
- When you need simple synchronous HTTP calls.
- When you're coming from `RestTemplate` and want something more modern.
- When you don't need a fully reactive flow like `WebClient`.

**Interview summary:**
- `RestClient` = modern, synchronous HTTP client, cleaner than `RestTemplate`.
- `WebClient` = reactive/non-blocking option.
- `RestTemplate` = legacy, still works, but discouraged for new code.

---

### "What is AOP (Aspect-Oriented Programming) in Spring? Where have you seen it used?"

AOP = executing cross-cutting code (logging, auditing, security, metrics) **WITHOUT modifying business logic**.
Spring uses it internally in: `@Transactional`, `@Cacheable`, `@Retryable`, `@Async`, `@PreAuthorize`.

---

#### 🏷️ AOP annotations — what each one does

```
@Aspect          → marks the class as an "aspect" (a container of advice)
@Component       → needed for Spring to detect it and register it as a bean

@Before          → runs BEFORE the method
@After           → ALWAYS runs after (whether it finishes normally or throws)
@AfterReturning  → only runs if the method finishes WITHOUT an exception (you can see the result)
@AfterThrowing   → only runs if the method throws an exception (you can see the exception)
@Around          → wraps the method entirely: YOU decide when it runs and what it returns
                   it's the most powerful and the most used
```

```java
@Aspect
@Component
public class BankingAspect {

    // ─── @Before ─────────────────────────────────────────────────────────────
    // Runs BEFORE the method executes
    // Useful for: pre-validations, entry logging, access auditing
    @Before("execution(* com.bank.payment..*Service.*(..))")
    public void logMethodEntry(JoinPoint jp) {
        log.info("→ Calling: {}.{}()",
            jp.getTarget().getClass().getSimpleName(),
            jp.getSignature().getName());
    }

    // ─── @After ──────────────────────────────────────────────────────────────
    // ALWAYS runs afterward, whether there's an exception or not
    // Useful for: releasing resources, cleaning up context (like finally in try/catch)
    @After("execution(* com.bank.payment..*Service.*(..))")
    public void logMethodExit(JoinPoint jp) {
        log.info("← Exiting: {}", jp.getSignature().getName());
    }

    // ─── @AfterReturning ─────────────────────────────────────────────────────
    // Only runs when the method finishes WITHOUT an exception
    // Useful for: auditing successful operations, success metrics
    // "returning" = name of the variable Spring populates with the return value
    @AfterReturning(
        pointcut = "execution(* com.bank.payment.PaymentService.processPayment(..))",
        returning = "result"
    )
    public void auditSuccessfulPayment(JoinPoint jp, Object result) {
        Payment payment = (Payment) result;
        auditRepo.save(new AuditLog("PAYMENT_SUCCESS", payment.getId()));
    }

    // ─── @AfterThrowing ──────────────────────────────────────────────────────
    // Only runs when the method throws an exception
    // Useful for: alerts, error logging with context, failure metrics
    // "throwing" = name of the variable Spring populates with the exception
    @AfterThrowing(
        pointcut = "execution(* com.bank.payment..*Service.*(..))",
        throwing = "ex"
    )
    public void handleServiceException(JoinPoint jp, Exception ex) {
        log.error("❌ Error in {}.{}(): {}",
            jp.getTarget().getClass().getSimpleName(),
            jp.getSignature().getName(),
            ex.getMessage());
        alertingService.notify("Service error", ex);
    }

    // ─── @Around ─────────────────────────────────────────────────────────────
    // Wraps the method: you can run code BEFORE and AFTER
    // YOU decide whether the method runs or not (pjp.proceed())
    // You can modify the input arguments or the return value
    // Useful for: measuring time, retries, manual caching, circuit breaker
    @Around("@annotation(com.bank.annotation.Monitored)")
    public Object measureExecutionTime(ProceedingJoinPoint pjp) throws Throwable {
        long start = System.currentTimeMillis();
        try {
            Object result = pjp.proceed();   // ← executes the original method
            long elapsed = System.currentTimeMillis() - start;
            log.info("✅ {}() took {}ms", pjp.getSignature().getName(), elapsed);
            return result;
        } catch (Exception ex) {
            long elapsed = System.currentTimeMillis() - start;
            log.error("❌ {}() failed after {}ms", pjp.getSignature().getName(), elapsed);
            throw ex;                         // ← re-throws so the error isn't hidden
        }
    }
}
```

---

#### 🎯 Pointcuts — how you tell it which methods to apply to

The pointcut is the **expression that filters** which methods the advice applies to. There are several types:

```java
// ── execution() ─────────────────────────────────────────────────────────────
// The most used. Filters by method signature.
// Syntax: execution([modifier] return-type [class.]method(parameters))

// All methods of all @Service classes in the payment package:
@Around("execution(* com.bank.payment..*Service.*(..))")
//                 ↑           ↑↑         ↑    ↑↑↑
//            any return    package and  any   any
//            type          subpackages  class arg

// Only public methods that return Payment:
@Before("execution(public com.bank.model.Payment *(..))")

// Only the processPayment method with a single PaymentRequest argument:
@Before("execution(* processPayment(com.bank.dto.PaymentRequest))")

// ── @annotation() ───────────────────────────────────────────────────────────
// Applies to methods that have a SPECIFIC ANNOTATION
// ← THE CLEANEST AND MOST RECOMMENDED for opt-in functionality

// First you define your annotation:
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Monitored { }

// Then the pointcut references it:
@Around("@annotation(com.bank.annotation.Monitored)")

// Usage on any method of any class:
@Monitored
public Payment processPayment(PaymentRequest req) { ... }

// ── within() ────────────────────────────────────────────────────────────────
// Applies to ALL methods of a class or package
// Broader than execution(): doesn't specify a signature, only where the method is

@Before("within(com.bank.payment.*)")         // all methods in the payment package
@Before("within(com.bank.payment..*)")        // subpackages too (..)
@Before("within(@org.springframework.stereotype.Service *)")  // all @Service classes

// ── @within() ───────────────────────────────────────────────────────────────
// Applies to classes that have a SPECIFIC ANNOTATION (at class level)
// Difference from @annotation: @within looks at the CLASS's annotation,
//                              @annotation looks at the METHOD's annotation

@Before("@within(com.bank.annotation.Audited)")   // all classes with @Audited
// Usage:
@Audited                                           // annotation on the class
@Service
public class PaymentService { ... }                // all its methods are covered

// ── bean() ──────────────────────────────────────────────────────────────────
// Applies to methods of a specific bean by its NAME in the Spring context
// Useful when you can't modify the class but you know the bean's name

@Before("bean(paymentService)")                    // only the bean named "paymentService"
@Before("bean(*Service)")                          // all beans whose name ends in Service

// ── args() ──────────────────────────────────────────────────────────────────
// Filters by the TYPE OF THE METHOD'S ARGUMENTS
// Less commonly used, but useful for intercepting all methods that receive a certain type

@Before("args(com.bank.dto.PaymentRequest)")       // methods with PaymentRequest as an arg
```

---

#### 📌 When to use each pointcut — practical rule

```
execution()      → when you know exactly WHICH METHODS to intercept (fine control)
@annotation()    → when you want the developer to "opt in" to the functionality
                   It's the cleanest: only methods with @MyAnnotation are affected
within()         → when you want to cover an ENTIRE package or layer without exceptions
@within()        → when you want to cover all classes with a class-level annotation
bean()           → when working with third-party beans you can't annotate
```

---

#### 🔗 Combining pointcuts with &&, ||, !

```java
@Aspect
@Component
public class AuditAspect {

    // Only public methods of @Service classes that are NOT getters/finders
    @Pointcut("within(@org.springframework.stereotype.Service *)" +
              " && execution(public *(..))" +
              " && !execution(* find*(..))" +
              " && !execution(* get*(..))")
    public void writeOperations() { }      // ← named pointcut, reusable

    @Around("writeOperations()")           // reference to the pointcut above
    public Object auditWrite(ProceedingJoinPoint pjp) throws Throwable {
        Object result = pjp.proceed();
        auditService.record(pjp.getSignature().getName(), pjp.getArgs());
        return result;
    }
}
```

---

#### 💡 Full real example — automatic auditing in banking

```java
// 1. Define the annotation
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Auditable {
    String action();   // "PAYMENT_CREATE", "ACCOUNT_DEBIT"...
}

// 2. The aspect
@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private final AuditRepository auditRepo;

    @Around("@annotation(auditable)")   // Spring injects the method's annotation here
    public Object audit(ProceedingJoinPoint pjp, Auditable auditable) throws Throwable {

        String userId = SecurityContextHolder.getContext()
            .getAuthentication().getName();

        try {
            Object result = pjp.proceed();
            // Only reaches here if there was no exception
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

// 3. Usage — clean, no auditing code inside the business logic
@Service
public class PaymentService {

    @Auditable(action = "PAYMENT_CREATE")    // ← a single line
    public Payment createPayment(PaymentRequest req) {
        // only business logic here, no auditing code
        return paymentRepo.save(Payment.from(req));
    }

    @Auditable(action = "ACCOUNT_DEBIT")
    public void debitAccount(String iban, BigDecimal amount) {
        // ...
    }
}
```

> `@Transactional` **is AOP** under the hood: Spring creates a proxy around your class and wraps each call with begin/commit/rollback. When you call `paymentService.createPayment()`, you're actually calling Spring's **proxy**, which runs the advice before/after the real method.

---

### "What is `@Cacheable` and when would you use it?"

```java
// Caches a method's result. If called again with the same parameters
// → returns the cached result without executing the method

@Service
public class ExchangeRateService {

    @Cacheable(value = "exchangeRates", key = "#currency")
    public BigDecimal getRate(String currency) {
        return externalApiClient.fetchRate(currency);  // expensive HTTP call
        // The second time it's called with "USD" → returns directly from the cache
    }

    @CacheEvict(value = "exchangeRates", allEntries = true)
    @Scheduled(fixedRate = 300_000)  // clears the cache every 5 minutes
    public void evictCache() { }
}
```

```yaml
# application.yml — using Redis as the cache
spring:
  cache:
    type: redis
  data:
    redis:
      host: localhost
      port: 6379
```

> In banking: exchange rates, fee tariffs, product configuration data → perfect for caching. Account balances → NOT (they must always be fresh).

---

### "What does `@Async` do? What do you need to keep in mind?"

```java
// Runs the method on a separate thread (doesn't block the caller)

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

    @Async   // the caller gets control back immediately
    public CompletableFuture<Void> sendEmail(String to, String subject) {
        emailClient.send(to, subject);   // can take 2s, doesn't block the caller
        return CompletableFuture.completedFuture(null);
    }
}

// ⚠️ Interview trap: @Async does NOT work if you call the method
// from the SAME bean (self-invocation). Spring can't intercept
// the internal call because it bypasses the proxy.
// Solution: inject the bean itself or move the method to another @Service
```

---

### "What is `@ControllerAdvice`? How do you handle exceptions globally?"

```java
// Without @ControllerAdvice: each controller handles its own exceptions → duplicated code
// With @ControllerAdvice: a single place for ALL of the app's exceptions

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(PaymentNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ProblemDetail handleNotFound(PaymentNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        // ProblemDetail = RFC 7807 standard → structured JSON response
    }

    @ExceptionHandler(InsufficientFundsException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ProblemDetail handleInsufficientFunds(InsufficientFundsException ex) {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.UNPROCESSABLE_ENTITY);
        problem.setTitle("Insufficient funds");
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

### "What's the difference between `@RestController` and `@Controller`?"

```
@Controller        → returns the NAME of a view (HTML with Thymeleaf, etc.)
                     return "payments/list";  ← looks for templates/payments/list.html

@RestController    → equivalent to @Controller + @ResponseBody on ALL methods
                     returns the object directly serialized as JSON
                     return payments;  ← serializes to [{...},{...}]

In microservices you'll always use @RestController.
@Controller is for traditional web applications with SSR (Server-Side Rendering).
```

---

### "How do you validate input data in Spring Boot?"

```java
// 1. Validation annotations on the DTO (Bean Validation / Jakarta Validation)
public record CreatePaymentRequest(
    @NotNull(message = "Amount is required")
    @DecimalMin(value = "0.01", message = "Minimum amount is 0.01")
    @DecimalMax(value = "999999.99", message = "Maximum amount is 999,999.99")
    BigDecimal amount,

    @NotBlank(message = "Currency is required")
    @Size(min = 3, max = 3, message = "Must be an ISO 4217 code: EUR, USD...")
    String currency,

    @NotBlank
    @Pattern(regexp = "^ES\\d{22}$", message = "Invalid Spanish IBAN")
    String debtorIban
) { }

// 2. Enable validation in the controller with @Valid
@PostMapping("/v1/payments")
public ResponseEntity<Payment> create(@Valid @RequestBody CreatePaymentRequest request) {
    // If validation fails → Spring throws MethodArgumentNotValidException automatically
    // → @ControllerAdvice catches it and returns 400 with error details
}
```

---

### "What is the Builder pattern and when do you use it?"

```java
// Without Builder: an 8-parameter constructor → unreadable and error-prone
new Payment(id, amount, currency, status, debtorIban, creditorIban, createdAt, metadata);
// Was the third parameter currency or status? → hard to catch error

// With Builder (Lombok @Builder): clear and flexible
Payment payment = Payment.builder()
    .id(UUID.randomUUID().toString())
    .amount(BigDecimal.valueOf(500))
    .currency("EUR")
    .status(PaymentStatus.PENDING)
    .debtorIban("ES91...")
    .creditorIban("DE89...")
    .createdAt(Instant.now())
    .build();

// With Lombok:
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

## 📌 Summary — The most repeated Mid-level (4 years) questions

| Question | What they want to see |
|---|---|
| `==` vs `.equals()` | That you understand memory and references |
| Streams | That you write modern, functional code |
| Checked vs Unchecked | That you design error handling well |
| `@Transactional` propagation | That you truly understand transactions |
| Spring Security + JWT | That you've implemented real authentication |
| `@Async` self-invocation trap | That you know the limits of Spring proxies |
| `@ControllerAdvice` | That you have judgment for structuring an API |
| AOP | That you understand how Spring works internally |
| Bean scopes | That you understand object lifecycles |
| N+1 in JPA | That you've dealt with real performance issues |
