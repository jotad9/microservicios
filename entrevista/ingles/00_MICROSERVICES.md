# 🧩 Microservices vs Monolith — The Fundamentals EVERYONE Asks First

> [← Back to index](./README.md)
>
> ⚠️ **Why this file exists:** the rest of the guide (`01_ARQUITECTURA.md`) goes straight
> into advanced patterns (Hexagonal, Saga, CQRS). But in the interview, BEFORE those
> patterns, they ask you the basics: "what is a microservice?", "why not just keep a
> monolith?". If you stumble here, it doesn't matter how well you explain Saga afterward.
> This file covers that foundation.

---

## 1️⃣ "What is a microservice?"

### The definition you should give

> A **microservice** is a **small, independent, and autonomous** deployment unit that
> implements a specific business capability (a "bounded context"), has **its own
> database**, can be deployed separately from the rest, and communicates with other
> services via APIs (REST, gRPC) or messaging (Kafka).

### The 5 characteristics you should ALWAYS mention

```
1. SINGLE RESPONSIBILITY     → One service = one business domain (payment-service, 
                                 account-service, fraud-service...)

2. OWN DATABASE               → No one else can touch payment-service's DB 
                                 directly. Only through its API.

3. INDEPENDENT DEPLOYMENT     → You can deploy fraud-service without touching 
                                 payment-service. No coordinating releases 
                                 across 20 teams at once.

4. INDEPENDENT SCALING        → If fraud-service gets heavy traffic on Black Friday, 
                                 you scale ONLY that service (more pods), not the 
                                 whole system.

5. INDEPENDENT TECHNOLOGY     → payment-service can be Java/Spring Boot, 
                                 fraud-service can be Python with ML — each one 
                                 picks its own stack (though banks tend to 
                                 standardize).
```

### Visual example — a bank split into microservices

```
┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐
│  account-   │  │  payment-   │  │   fraud-    │  │notification-│
│  service    │  │  service    │  │  service    │  │  service    │
│             │  │             │  │             │  │             │
│  own DB     │  │  own DB     │  │  own DB     │  │  own DB     │
│  (Oracle)   │  │  (Oracle)   │  │  (MongoDB)  │  │  (PostgreSQL)│
└─────────────┘  └─────────────┘  └─────────────┘  └─────────────┘
       │                │                │                │
       └────────────────┴────────────────┴────────────────┘
                    They talk via REST / Kafka
                    They NEVER access each other's DB directly
```

---

## 2️⃣ "What is a monolith? How is it different from a microservice?"

### The definition you should give

> A **monolith** is an application where **all the code lives in a single deployable**
> (one WAR/JAR): accounts, payments, fraud, and notification logic all live in the SAME
> process, share the SAME database, and get deployed ALL TOGETHER every time.

### Full comparison table (the most typical question)

| Aspect | Monolith | Microservices |
|---|---|---|
| **Deployment** | All together, one artifact | Independent, service by service |
| **Database** | One shared DB | One DB per service |
| **Scaling** | You scale the WHOLE app (even if only 1 module needs it) | You scale ONLY the service that needs it |
| **Technology** | One stack for everything | Each service can pick its own stack |
| **Internal communication** | Java method calls (in-process, fast) | Network calls (HTTP/Kafka, slower) |
| **Initial complexity** | ✅ Low (everything in one place) | ❌ High (networking, service discovery, distributed tracing) |
| **Complexity at scale** | ❌ High (coupled code, "big ball of mud") | ✅ Lower (each team owns its service) |
| **Testing** | ✅ Simpler (everything in the same process) | ❌ More complex (mocks, contract testing) |
| **Transactions** | ✅ Native ACID (one DB) | ❌ Requires Saga (no real distributed transaction) |
| **Failure of one module** | ❌ Can take down the WHOLE app | ✅ Isolated (with a Circuit Breaker) |
| **Teams** | One large team, or several stepping on each other's code | Small teams, each owning its service (Conway's Law) |
| **Startup time** | Slow if the app is large | Fast (each service is small) |
| **Latency** | ✅ Low (everything in memory) | ❌ Higher (network calls between services) |

### Code example — the real difference

```java
// ═══════════════════════════════════════════════════════
// MONOLITH: everything in the same process, direct method call
// ═══════════════════════════════════════════════════════
@Service
public class OrderService {
    @Autowired
    private PaymentService paymentService;    // ← same JAR, same process
    @Autowired
    private InventoryService inventoryService; // ← same JAR, same process
    
    @Transactional  // ← ONE ACID transaction covers EVERYTHING
    public void createOrder(Order order) {
        inventoryService.reserveStock(order);   // Java method call, ~microseconds
        paymentService.charge(order);            // Java method call, same transaction
        // If anything fails, automatic ROLLBACK of EVERYTHING (same DB)
    }
}

// ═══════════════════════════════════════════════════════
// MICROSERVICES: NETWORK call, no shared transaction
// ═══════════════════════════════════════════════════════
@Service
public class OrderService {  // lives in order-service, a SEPARATE process
    @Autowired
    private RestClient paymentServiceClient;    // ← HTTP call to ANOTHER service
    @Autowired
    private RestClient inventoryServiceClient;  // ← HTTP call to ANOTHER service
    
    public void createOrder(Order order) {
        // NETWORK call (milliseconds, can fail on timeout, network being down...)
        inventoryServiceClient.post().uri("/reserve").body(order).retrieve();
        
        // NETWORK call to ANOTHER service with ITS OWN database
        paymentServiceClient.post().uri("/charge").body(order).retrieve();
        
        // If the second step fails, the first one is ALREADY committed (no automatic rollback)
        // → this is where you need the SAGA pattern (see 01_ARQUITECTURA.md)
    }
}
```

---

## 3️⃣ "Why would you (or wouldn't you) migrate a monolith to microservices?"

### Real advantages of microservices (the case FOR)

```
✅ Independent scaling         → Black Friday: scale payment-service x10, 
                                   not the whole app
✅ Independent deployments     → A bug in notification-service doesn't block 
                                   the payment-service release
✅ Autonomous teams             → Each team deploys whenever it wants, without 
                                   coordinating with the others
✅ Resilience                   → If fraud-service goes down, payment-service 
                                   keeps working (with a fallback)
✅ The right technology         → fraud-service can use Python/ML without 
                                   forcing it on the whole system
```

### Real disadvantages (what a senior interviewer expects you to know)

```
❌ Operational complexity      → You need Kubernetes, service discovery, 
                                   distributed tracing (Jaeger/Zipkin), 
                                   an API Gateway — none of this exists in a monolith

❌ Network latency              → An operation that was a method call in the 
                                   monolith (microseconds) is now an HTTP call 
                                   (milliseconds)

❌ Distributed transactions     → There's no ACID across services. You need Saga 
                                   with compensations, which is MORE COMPLEX 
                                   than a simple @Transactional

❌ Harder testing                → You need mocks, contract testing (Pact), 
                                   integration environments with Testcontainers

❌ Eventual consistency          → Data between services is NOT synchronized 
                                   instantly, there's a delay (see 04_IDEMPOTENCIA.md)

❌ Harder debugging               → An error could come from ANY of 10 
                                   services — you need distributed tracing

❌ Infrastructure cost            → More services = more pods = more resources 
                                   (even if each one is small)
```

### The mature answer for the interviewer

> 💬 *"Microservices are NOT free. I wouldn't use them just because they're trendy. The
> right question is: is my team going to grow a lot? Do different parts of the system
> have very different scaling needs? Do I need to deploy parts of the system
> independently? If the answer is yes, microservices are worth their operational
> complexity. If I have a small team and an app that doesn't need differentiated
> scaling, a well-designed monolith (modular, with clear bounded contexts) is simpler
> and faster to develop. In fact, many companies start with a 'modular monolith' and
> extract microservices only when the real pain shows up — this is called 'Monolith
> First'."*

---

## 4️⃣ "What is a 'modular monolith' and why is it sometimes better to start that way?"

```java
// MODULAR monolith: one deployable, but with clear domain separation
// (ready to be extracted into microservices later if needed)

monolith/
├── payment-module/       ← separate Java package, with its own public interface
│   ├── PaymentService.java
│   └── internal/         ← everything internal, NOT accessible from other modules
├── account-module/
│   ├── AccountService.java
│   └── internal/
├── fraud-module/
│   ├── FraudService.java
│   └── internal/

// Modules talk to each other through WELL-DEFINED INTERFACES, they do NOT 
// access other modules' internal tables directly (even though they share 
// the same physical DB)

// If fraud-module ever needs to scale separately,
// it ALREADY has a clear interface → extracting it to a microservice is easier
```

> **Martin Fowler calls this "Monolith First":** start with a well-modularized monolith,
> and extract microservices only when you have real evidence you need to
> (not upfront, "just in case").

---

## 5️⃣ "How would you migrate a legacy monolith to microservices without stopping the business?"

### The Strangler Fig pattern — VERY commonly asked in banking

```
The name comes from a plant that grows around a tree and gradually
"strangles" it until it fully replaces it, without the tree dying all at once.

STEP 1: The legacy monolith keeps running at 100%
┌─────────────────────────────┐
│      LEGACY MONOLITH        │  ← all traffic goes through here
│  (accounts, payments, fraud)│
└─────────────────────────────┘

STEP 2: Put an API Gateway in front, extract the FIRST module (the least risky one)
┌──────────────┐     ┌─────────────────────────┐
│ API Gateway  │────▶│   LEGACY MONOLITH        │
│ (router)     │     │  (accounts, payments)    │
└──────┬───────┘     └─────────────────────────┘
       │
       └──────────▶  ┌─────────────────┐
                      │  fraud-service   │  ← NEW microservice
                      │  (already migrated) │
                      └─────────────────┘

STEP 3: Repeat with the next module, little by little
┌──────────────┐     ┌─────────────────────────┐
│ API Gateway  │────▶│   LEGACY MONOLITH        │
│              │     │  (only accounts left)   │
└──────┬───────┘     └─────────────────────────┘
       │
       ├──────────▶  ┌─────────────────┐
       │              │  fraud-service   │
       │              └─────────────────┘
       └──────────▶  ┌─────────────────┐
                      │ payment-service  │  ← second module migrated
                      └─────────────────┘

STEP 4: The monolith is left "empty" (strangled) and gets switched off
```

**Why this is the right answer in banking:**
> *"In banking you can't 'stop the system and rewrite it' — there's real money at stake
> 24/7. The Strangler Fig pattern lets you migrate module by module, with the monolith
> and the new microservices running IN PARALLEL for months or years, progressively
> redirecting traffic through an API Gateway. I'd start with the LOWEST-risk,
> HIGHEST-value module (e.g. notifications), not the payments core."*

---

## 6️⃣ Components of a microservices architecture (the missing pieces)

### API Gateway — the single entry point

```
Without an API Gateway:
Client → knows the IPs/URLs of 10 different microservices ❌ (fragile, insecure)

With an API Gateway:
Client → ONE SINGLE entry point → the Gateway routes internally

┌─────────┐      ┌──────────────┐      ┌─────────────────┐
│ Client  │─────▶│ API Gateway  │─────▶│ account-service  │
└─────────┘      │ (Kong/Zuul/  │─────▶│ payment-service  │
                  │  Spring      │─────▶│ fraud-service    │
                  │  Cloud       │
                  │  Gateway)    │
                  └──────────────┘
```

**API Gateway responsibilities:**
```
✅ Routing           → /accounts/** goes to account-service, /payments/** to payment-service
✅ Authentication     → validates the JWT ONCE, not in every microservice
✅ Rate limiting      → protects the backend from abuse
✅ Load balancing     → spreads traffic across a service's replicas
✅ Circuit breaking   → can cut off traffic to a service that's down
✅ Central logging    → a single point to trace all incoming requests
```

### Service Discovery — how services find each other

```
Problem: in Kubernetes, payment-service pods can have
different IPs every time they restart. How does order-service
know where payment-service is RIGHT NOW?

Solution: Service Discovery (Eureka, Consul, or Kubernetes' internal DNS)

order-service asks: "where is payment-service?"
Service Registry replies: "it's at these 3 IPs: 10.0.1.5, 10.0.1.8, 10.0.1.12"
order-service picks one (load balancing) and makes the call

// In Kubernetes, this is SIMPLER: you use the K8s Service's name
// and internal DNS resolves it automatically to an available pod
RestClient client = RestClient.create("http://payment-service");  
// K8s resolves "payment-service" automatically, no Eureka needed
```

### Config Server — centralized configuration

```
Problem: 20 microservices, each with its own application.yml.
If you change a DB URL, do you have to redeploy all 20?

Solution: Spring Cloud Config Server centralizes configuration
in a Git repository, and services read it on startup (or hot-reload it)

┌─────────────────┐
│  Config Server   │──── reads from ────▶  Git repo (each service's application.yml)
└────────┬─────────┘
         │
   ┌─────┼─────┬─────────┐
   ▼     ▼     ▼         ▼
account payment fraud  notification
-service -service -service -service
```

### Service Mesh (Istio/Linkerd) — quick mention (advanced level)

```
In VERY large systems, a Service Mesh adds a "sidecar" layer 
(proxy) to every pod that automatically handles:
- mTLS between services (security)
- Retry, timeout, circuit breaking (no code in the app)
- Observability (automatic metrics for every call)

Already mentioned in 07_SEGURIDAD.md for mTLS. Just mention it exists
if you're asked "how would you manage mTLS at scale" — you don't need
to master it in depth for a mid/senior role.
```

---

## 7️⃣ "What is 'Database per Service' and why is it so important?"

### The golden rule of microservices

```
❌ FORBIDDEN: two microservices accessing the SAME DB table directly

payment-service ──┐
                   ├──▶  [ SAME DATABASE ]  ❌ TIGHT COUPLING
fraud-service ─────┘

If you change a column payment-service uses, fraud-service breaks
without anyone knowing until production. It's a monolith disguised as microservices.

✅ CORRECT: each service with its own DB, communication only via API/events

payment-service ──▶ [payment DB]
       │ (publishes a Kafka event: PaymentProcessed)
       ▼
fraud-service ──▶ [fraud DB]  (keeps its OWN copy of the data it needs)
```

### The problem this creates (and how it's solved)

```java
// Trick question: "If each service has its own DB, 
// how do I run a query that needs data from SEVERAL services?"

// ❌ NO: JOIN across different services' databases (impossible/anti-pattern)

// ✅ SOLUTION 1: API Composition — the client (or an aggregator service) 
//    calls several services and combines the results
public OrderDetails getOrderDetails(String orderId) {
    Order order = orderServiceClient.get(orderId);
    Payment payment = paymentServiceClient.getByOrderId(orderId);
    Shipment shipment = shipmentServiceClient.getByOrderId(orderId);
    return new OrderDetails(order, payment, shipment);  // combine in memory
}

// ✅ SOLUTION 2: CQRS with a materialized view — a "read" service 
//    keeps an up-to-date denormalized copy via Kafka events
//    (already covered in 01_ARQUITECTURA.md, Question 4)
```

---

## 8️⃣ Trick questions asked in banking (Santander, BBVA, CaixaBank)

### "How many microservices would a typical bank have?"

> There's no magic number. The key is the size of the **bounded context** (business
> domain), not an arbitrary count. Typical examples: account-service, payment-service,
> card-service, loan-service, fraud-service, notification-service, customer-service,
> kyc-service (Know Your Customer)... Amazon's rule is the "two-pizza team": a team
> that can be fed with 2 pizzas (6-8 people) should be able to own and maintain its
> services.

### "What if two microservices need the SAME entity, like 'Account'?"

> Each service keeps ITS OWN version of "Account" with only the fields it
> needs (this is sometimes called a "Bounded Context" in Domain-Driven Design).
> `account-service` has the full Account (IBAN, balance, history...).
> `fraud-service` only needs accountId + balance + country, so its "Account"
> is a much smaller object, synchronized via Kafka events. That's not bad
> duplication — it's service autonomy.

### "If you had to choose TODAY: monolith or microservices for a new project?"

> An honest, mature answer: *"It depends on the context. For a new product with a
> small team and still-uncertain requirements, I'd start with a well-designed MODULAR
> monolith — it's faster to iterate on and I'm not paying the operational cost of
> microservices I don't need yet. I'd extract microservices once I have real evidence:
> a module that needs to scale differently, a team that needs deployment autonomy, or
> a domain that has become very complex. For an ALREADY established bank with large
> teams and very different scaling needs (payments vs. reporting, for example),
> microservices make a lot more sense from the start."*

### "How do you test a microservices system?"

```
Testing levels (the distributed testing pyramid):

1. Unit tests           → each service, in isolation (JUnit + Mockito)
2. Contract testing     → Pact: verifies the contract between services 
                           doesn't break WITHOUT needing to spin up the whole system
3. Integration tests    → Testcontainers: spins up a real DB/Kafka in Docker 
                           for the service under test
4. End-to-end tests     → the FULL system deployed in a test environment
                           (few of these — slow and brittle — only critical cases)

// See 09_TESTING_DEVOPS.md for more detail on Testcontainers and Pact
```

---

## 🎤 Closing script — how to structure the full answer

If you're asked "Explain microservices to me" openly, here's the winning structure:

```
1. DEFINITION (10 seconds)
   "A microservice is an independently deployable unit, with its own 
   database, that implements a specific business domain."

2. CONTRAST with a monolith (15 seconds)
   "Unlike a monolith where everything shares a process and a DB, each 
   microservice is deployed and scaled independently."

3. Honest TRADE-OFFS (20 seconds)
   "I gain independent scaling and autonomous teams, but I pay for it with 
   operational complexity: I need service discovery, distributed tracing, 
   and instead of ACID transactions I use the Saga pattern."

4. CONCRETE banking EXAMPLE (15 seconds)
   "In a bank, I'd separate account-service, payment-service, and fraud-service, 
   each with its own DB, communicating via Kafka for events like 
   PaymentProcessed, using an API Gateway as the single entry point."

5. MATURITY (10 seconds, optional but adds a lot)
   "I wouldn't use them just because they're trendy — if the team is small 
   and the domain doesn't justify it, a well-designed modular monolith is 
   simpler and faster."
```

**In 70 seconds this demonstrates both technical knowledge and business judgment —
exactly what a senior interviewer at Santander is looking for.** 💪

---

## 📌 Final checklist — Before the interview

- [ ] I can define "microservice" in one sentence without hesitating
- [ ] I can give 5 clear differences between monolith and microservices (table)
- [ ] I can name 3 real advantages AND 3 real disadvantages of microservices (unbiased)
- [ ] I know the Strangler Fig pattern for migrations
- [ ] I know what "Database per Service" is and why it's a rule, not a suggestion
- [ ] I know what an API Gateway does (5 responsibilities)
- [ ] I know what Service Discovery is and why K8s sometimes doesn't need Eureka
- [ ] I have a mature opinion on "when NOT to use microservices"
- [ ] I can connect this to Saga, CQRS, and Kafka (already covered in `01_ARQUITECTURA.md`)