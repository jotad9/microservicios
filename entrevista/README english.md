# 🏦 Interview Guide — Corporate Banking Backend
## Java / Spring Boot / Microservices

> Complete preparation for a backend developer position in corporate banking.
> All content is based on real situations and questions from technical interviews with senior managers.
> Spanish version: [`README.md`](./README.md) · folder [`español/`](./espa%C3%B1ol/)

---

## 📂 Structure of this guide

```
entrevista/
├── README english.md                      ← You are here (general index)
└── ingles/
    ├── 00_MICROSERVICES.md                ← Monolith vs microservices, Strangler Fig, API Gateway
    ├── 01_ARCHITECTURE.md                 ← Microservices design, Saga, CQRS
    ├── 02_JAVA_SPRING.md                  ← Spring Boot, JPA, WebFlux, versioning
    ├── 03_KAFKA_MESSAGING.md              ← Kafka, DLT, Avro, Schema Registry
    ├── 03_1_KAFKA_PARTITIONING.md         ← Partitions, key, hot partitions, rebalancing
    ├── 03_2_KAFKA_MESSAGE_TYPES.md        ← 🆕 What messages you send, SWIFT, producer/consumer, commits
    ├── 04_IDEMPOTENCY.md                  ← The most-asked topic in banking
    ├── 05_RESILIENCE.md                   ← Circuit Breaker, Retry, Bulkhead, Timeout
    ├── 06_DATABASES.md                    ← Oracle, MongoDB, indexes, migrations
    ├── 07_SECURITY.md                     ← OAuth2, mTLS, SWIFT/SEPA/ISO20022
    ├── 08_PERFORMANCE.md                  ← Latency, caching, profiling, 10k TPS
    ├── 09_TESTING_DEVOPS.md               ← Testcontainers, Pact, Tracing, Rollback, Grafana
    ├── 10_TEAMS_METHODOLOGY.md            ← Soft skills, technical debt, documentation
    ├── 11_SITUATIONAL_SCENARIOS.md        ← "What would happen if...?" — the real exam
    ├── 12_UNIX_LINUX.md                   ← Essential commands, logs, processes, Git
    ├── 13_ANGULAR.md                      ← Angular 17-21, Signals, forms, interceptors
    ├── 14_AWS (1).md                      ← IAM, VPC, EKS, Aurora, S3, MSK, DR
    ├── CACHE_AND_ANNOTATIONS.md           ← Spring Cache and typical annotations
    ├── 15_CONCURRENCY_THREADS.md          ← Threads, locks, ExecutorService, CompletableFuture
    ├── 15_1_CONCURRENCY_INTERVIEW_QUESTIONS.md ← 10 concurrency questions with model answers
    ├── 16_SDD_SPEC_FIRST.md               ← Spec-Driven Development with Spec Kit
    ├── 17_JAVA_CORE_ADVANCED.md           ← 🆕 JVM, GC, HashMap, BigDecimal, Java 17/21
    ├── 18_SPRING_AND_JPA_ADVANCED.md      ← 🆕 Proxies, @Transactional (6 traps), Lazy, Hikari, testing
    ├── 19_SQL_AND_TRANSACTIONS.md         ← 🆕 Whiteboard SQL, isolation, ledger, CAP, sharding
    ├── 20_REST_AND_HTTP.md                ← 🆕 Methods, HTTP codes, gRPC/GraphQL, webhooks, rate limit
    ├── 21_SYSTEM_DESIGN_DDD_AND_BANKING_DOMAIN.md ← 🆕 System design, DDD, ES/CQRS, PSD2/PCI/AML
    ├── 22_DOCKER_AND_CICD.md              ← 🆕 Dockerfile, extra K8s, pipeline, canary/blue-green, GitOps
    └── 23_BEHAVIORAL_AND_AGILE.md         ← 🆕 STAR, "I don't know the answer", Scrum, questions for them
```

---

## 🎯 Where to start?

### If you have **little time** (1-2 hours):
Read in this order — these are the topics that come up the most:
1. [`11_SITUATIONAL_SCENARIOS.md`](./ingles/11_SITUATIONAL_SCENARIOS.md) — real situations you'll be put in
2. [`04_IDEMPOTENCY.md`](./ingles/04_IDEMPOTENCY.md) — the star topic in banking
3. [`05_RESILIENCE.md`](./ingles/05_RESILIENCE.md) — Circuit Breaker is mandatory
4. [`01_ARCHITECTURE.md`](./ingles/01_ARCHITECTURE.md) — Saga and microservices design
5. [`03_2_KAFKA_MESSAGE_TYPES.md`](./ingles/03_2_KAFKA_MESSAGE_TYPES.md) — the "what messages do you send" question

### If you have **a full day**:
Read all files in numeric order (00 → 23).

### To **review right before the interview** (30 min):
Look for the `💬 For the interviewer` blocks in each file — ready-to-use scripts — and review the closing **Cheatsheets**.

### If you went blank in an interview:
Go to [`23_BEHAVIORAL_AND_AGILE.md`](./ingles/23_BEHAVIORAL_AND_AGILE.md) (section 5: protocol for when you don't know) and note each missed question in the corresponding file.

---

## 🗺️ Concept map — what each file covers

| File | Key concepts | Difficulty |
|---|---|---|
| [00 Microservices](./ingles/00_MICROSERVICES.md) | Monolith vs microservices, Strangler Fig, API Gateway | ⭐⭐⭐ |
| [01 Architecture](./ingles/01_ARCHITECTURE.md) | Hexagonal, Saga, Event-Driven, CQRS | ⭐⭐⭐⭐ |
| [02 Java & Spring](./ingles/02_JAVA_SPRING.md) | @Transactional, Vault, WebFlux, N+1, AOP | ⭐⭐⭐ |
| [03 Kafka](./ingles/03_KAFKA_MESSAGING.md) | Topics, DLT, Avro, Exactly-Once | ⭐⭐⭐⭐ |
| [03.1 Partitioning](./ingles/03_1_KAFKA_PARTITIONING.md) | Partition key, hot partitions, rebalancing | ⭐⭐⭐⭐ |
| [03.2 Message types](./ingles/03_2_KAFKA_MESSAGE_TYPES.md) 🆕 | Event vs command, SWIFT MT/MX, acks, commits, compaction | ⭐⭐⭐⭐ |
| [04 Idempotency](./ingles/04_IDEMPOTENCY.md) | Idempotency-Key, Redis SET NX, Outbox | ⭐⭐⭐⭐⭐ |
| [05 Resilience](./ingles/05_RESILIENCE.md) | Circuit Breaker, Retry, Bulkhead, Timeout | ⭐⭐⭐⭐ |
| [06 Databases](./ingles/06_DATABASES.md) | Indexes, Flyway, Oracle vs MongoDB | ⭐⭐⭐ |
| [07 Security](./ingles/07_SECURITY.md) | OAuth2, mTLS, SWIFT, ISO 20022, XSD | ⭐⭐⭐⭐⭐ |
| [08 Performance](./ingles/08_PERFORMANCE.md) | Profiling, Redis cache, 10k TPS | ⭐⭐⭐⭐ |
| [09 Testing & DevOps](./ingles/09_TESTING_DEVOPS.md) | Testcontainers, Pact, Tracing, Rollback, Grafana | ⭐⭐⭐ |
| [10 Teams](./ingles/10_TEAMS_METHODOLOGY.md) | Documentation, conflicts, technical debt | ⭐⭐ |
| [11 Scenarios](./ingles/11_SITUATIONAL_SCENARIOS.md) | 12 real situations with code | ⭐⭐⭐⭐⭐ |
| [12 Unix / Linux](./ingles/12_UNIX_LINUX.md) | Logs, processes, network, Git | ⭐⭐ |
| [13 Angular](./ingles/13_ANGULAR.md) | Signals, components, interceptors, forms | ⭐⭐⭐ |
| [14 AWS](./ingles/14_AWS%20(1).md) | IAM/IRSA, VPC, EKS, Aurora, S3 Object Lock, MSK, DR | ⭐⭐⭐⭐ |
| [14 Cache](./ingles/CACHE_AND_ANNOTATIONS.md) | @Cacheable, @CachePut, @CacheEvict, TTL | ⭐⭐ |
| [15 Concurrency](./ingles/15_CONCURRENCY_THREADS.md) | synchronized/volatile/Atomic, pools, CompletableFuture, virtual threads | ⭐⭐⭐⭐ |
| [15.1 Concurrency questions](./ingles/15_1_CONCURRENCY_INTERVIEW_QUESTIONS.md) | Counter, deadlock, ThreadLocal, ConcurrentHashMap | ⭐⭐⭐⭐ |
| [16 SDD Spec First](./ingles/16_SDD_SPEC_FIRST.md) | Spec Kit, UC/BR/AC, Given/When/Then, traceability | ⭐⭐⭐ |
| [17 Advanced Java Core](./ingles/17_JAVA_CORE_ADVANCED.md) 🆕 | JVM/GC, memory leak, equals/hashCode, HashMap, BigDecimal, sealed | ⭐⭐⭐⭐ |
| [18 Advanced Spring & JPA](./ingles/18_SPRING_AND_JPA_ADVANCED.md) 🆕 | Proxy, @Transactional traps, Lazy, auto-config, test slices | ⭐⭐⭐⭐ |
| [19 SQL & transactions](./ingles/19_SQL_AND_TRANSACTIONS.md) 🆕 | Isolation, window functions, double-entry ledger, CAP | ⭐⭐⭐⭐ |
| [20 REST & HTTP](./ingles/20_REST_AND_HTTP.md) 🆕 | PUT/PATCH, 400/422/409, HATEOAS, cursor, gRPC, webhooks | ⭐⭐⭐ |
| [21 Design, DDD & domain](./ingles/21_SYSTEM_DESIGN_DDD_AND_BANKING_DOMAIN.md) 🆕 | Design method, aggregates, Event Sourcing, PSD2/PCI/AML, reconciliation | ⭐⭐⭐⭐⭐ |
| [22 Docker & CI/CD](./ingles/22_DOCKER_AND_CICD.md) 🆕 | Multi-stage, JVM in container, pipeline, canary, GitOps, DORA | ⭐⭐⭐ |
| [23 Behavioral & Agile](./ingles/23_BEHAVIORAL_AND_AGILE.md) 🆕 | STAR, "I don't know", Scrum/Kanban, code review, closing questions | ⭐⭐ |

---

## 💡 How to use this guide in the interview

### The structure that works for ANY question:
```
1. "The problem this solves is..."              ← shows you understand the why
2. "My implementation has these parts..."       ← technical structure
3. "In production I would detect it with..."    ← metrics, logs, tracing
4. "The trade-off of this solution is..."       ← what sets seniors apart
```

### Words you must mention in banking:
- **Eventual consistency** vs **ACID** — when to use each
- **Idempotency** — whenever payments come up
- **Exactly-once** — in any Kafka question (only real inside Kafka; outside, at-least-once + idempotency)
- **Compensation** — in distributed transactions (Saga)
- **Double-entry ledger** and **reconciliation** — when balances come up
- **Traceability** and **audit** — bank auditors are real
- **Regulatory** — PCI DSS, PSD2/SCA, GDPR, AML/KYC, Bank of Spain, SEPA compliance

---

## 📋 Checklist before the interview

### Concepts you must be able to explain with code:
- [ ] Design a microservice with hexagonal architecture
- [ ] Implement Circuit Breaker with Resilience4j
- [ ] Explain Saga with compensating transactions
- [ ] Implement idempotency with Redis SET NX
- [ ] Configure DLT in Kafka with retry and backoff
- [ ] Validate an XML message against an XSD
- [ ] Explain the difference between Optimistic and Pessimistic Locking
- [ ] Design indexes on a table with millions of rows
- [ ] Perform a rollback in Kubernetes
- [ ] Explain the Outbox Pattern + Debezium
- [ ] 🆕 Describe what kind of messages you send through Kafka (event/command/state, key, headers, Avro)
- [ ] 🆕 Explain why `@Transactional` doesn't work on a self-invocation
- [ ] 🆕 Write on a whiteboard a query with `GROUP BY/HAVING` and a window function
- [ ] 🆕 Explain dirty read, non-repeatable read, phantom and lost update
- [ ] 🆕 Use `BigDecimal` correctly for money
- [ ] 🆕 Design a transfer system on a whiteboard (6 steps)
- [ ] 🆕 Write a multi-stage Dockerfile and explain canary vs blue/green

### Situations you must be able to reason through out loud:
- [ ] What happens if microservice B doesn't respond?
- [ ] What happens if Kafka redelivers the same message twice?
- [ ] What happens if the pod dies mid-payment?
- [ ] How do you prevent two users from buying the last item?
- [ ] How do you handle a Black Friday with 10x normal traffic?
- [ ] 🆕 How do you model an account balance? (immutable ledger)
- [ ] 🆕 How do you stop a cron from running on 3 pods at once?
- [ ] 🆕 What do you do when you don't know the answer in an interview?

---

*Generated on 04/28/2026 — Extended on 10/23/2026 with files 03.2 and 17-23 — Based on a corporate banking backend Java/Spring Boot position*
