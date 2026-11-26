# 🏦 Guía de Entrevista — Backend Banca Corporativa
## Java / Spring Boot / Microservicios

> Preparación completa para una vacante de desarrollador backend en banca corporativa.
> Todo el contenido está basado en situaciones y preguntas reales de entrevistas técnicas con managers senior.
> Versión en inglés: [`README english.md`](./README%20english.md) · carpeta [`ingles/`](./ingles/)

---

## 📂 Estructura de esta guía

```
entrevista/
├── README.md                              ← Estás aquí (índice general)
└── español/
    ├── 00_MICROSERVICIOS.md               ← Monolito vs microservicios, Strangler Fig, API Gateway
    ├── 01_ARQUITECTURA.md                 ← Diseño de microservicios, Saga, CQRS
    ├── 02_JAVA_SPRING.md                  ← Spring Boot, JPA, WebFlux, versioning
    ├── 03_KAFKA_MENSAJERIA.md             ← Kafka, DLT, Avro, Schema Registry
    ├── 03_1_KAFKA_PARTICIONADO.md         ← Particiones, key, hot partitions, rebalancing
    ├── 03_2_KAFKA_TIPOS_DE_MENSAJES.md    ← 🆕 Qué mensajes envías, SWIFT, producer/consumer, commits
    ├── 04_IDEMPOTENCIA.md                 ← El tema más preguntado en banca
    ├── 05_RESILIENCIA.md                  ← Circuit Breaker, Retry, Bulkhead, Timeout
    ├── 06_BASES_DE_DATOS.md               ← Oracle, MongoDB, índices, migraciones
    ├── 07_SEGURIDAD.md                    ← OAuth2, mTLS, SWIFT/SEPA/ISO20022
    ├── 08_RENDIMIENTO.md                  ← Latencia, caching, profiling, 10k TPS
    ├── 09_TESTING_DEVOPS.md               ← Testcontainers, Pact, Tracing, Rollback, Grafana
    ├── 10_EQUIPOS_METODOLOGIA.md          ← Soft skills, deuda técnica, documentación
    ├── 11_ESCENARIOS_SITUACIONALES.md     ← "¿Qué pasaría si...?" — el examen real
    ├── 12_UNIX_LINUX.md                   ← Comandos esenciales, logs, procesos, Git
    ├── 13_ANGULAR.md                      ← Angular 17-21, Signals, formularios, interceptores
    ├── 14_AWS.md                          ← IAM, VPC, EKS, Aurora, S3, MSK, DR
    ├── 14_CACHE_Y_ANOTACIONES.md          ← Spring Cache y anotaciones típicas
    ├── 15_CONCURRENCIA_HILOS.md           ← Hilos, locks, ExecutorService, CompletableFuture
    ├── 15_1_preguntas_entrevistas_concurrencias.md ← 10 preguntas de concurrencia con respuesta modelo
    ├── 16_SDD_SPEC_FIRST.md               ← Spec-Driven Development con Spec Kit
    ├── 17_JAVA_CORE_AVANZADO.md           ← 🆕 JVM, GC, HashMap, BigDecimal, Java 17/21
    ├── 18_SPRING_Y_JPA_AVANZADO.md        ← 🆕 Proxies, @Transactional (6 trampas), Lazy, Hikari, testing
    ├── 19_SQL_Y_TRANSACCIONES.md          ← 🆕 SQL de pizarra, aislamiento, ledger, CAP, sharding
    ├── 20_REST_Y_HTTP.md                  ← 🆕 Métodos, códigos HTTP, gRPC/GraphQL, webhooks, rate limit
    ├── 21_DISENO_DE_SISTEMAS_DDD_Y_DOMINIO_BANCA.md ← 🆕 Diseño de sistemas, DDD, ES/CQRS, PSD2/PCI/AML
    ├── 22_DOCKER_Y_CICD.md                ← 🆕 Dockerfile, K8s extra, pipeline, canary/blue-green, GitOps
    ├── 23_COMPORTAMENTALES_Y_AGILE.md     ← 🆕 STAR, "no sé la respuesta", Scrum, preguntas para ti
    └── OpenApi.yaml                       ← Contrato de ejemplo (SDD)
```

---

## 🎯 ¿Por dónde empezar?

### Si tienes **poco tiempo** (1-2 horas):
Lee en este orden — son los temas que más aparecen:
1. [`11_ESCENARIOS_SITUACIONALES.md`](./español/11_ESCENARIOS_SITUACIONALES.md) — situaciones reales que te pondrán
2. [`04_IDEMPOTENCIA.md`](./español/04_IDEMPOTENCIA.md) — el tema estrella en banca
3. [`05_RESILIENCIA.md`](./español/05_RESILIENCIA.md) — Circuit Breaker es obligatorio
4. [`01_ARQUITECTURA.md`](./español/01_ARQUITECTURA.md) — Saga y diseño de microservicios
5. [`03_2_KAFKA_TIPOS_DE_MENSAJES.md`](./español/03_2_KAFKA_TIPOS_DE_MENSAJES.md) — la pregunta de "qué mensajes envías"

### Si tienes **un día**:
Lee todos los archivos en orden numérico (00 → 23).

### Para **repasar antes de la entrevista** (30 min):
Busca los bloques `💬 Para el entrevistador` en cada archivo — son los guiones listos para usar — y repasa los **Cheatsheets** finales.

### Si te quedaste en blanco en una entrevista:
Ve a [`23_COMPORTAMENTALES_Y_AGILE.md`](./español/23_COMPORTAMENTALES_Y_AGILE.md) (sección 5: protocolo para cuando no sabes) y anota cada pregunta fallida en el archivo correspondiente.

---

## 🗺️ Mapa de conceptos — qué cubre cada archivo

| Archivo | Conceptos clave | Dificultad |
|---|---|---|
| [00 Microservicios](./español/00_MICROSERVICIOS.md) | Monolito vs microservicios, Strangler Fig, API Gateway | ⭐⭐⭐ |
| [01 Arquitectura](./español/01_ARQUITECTURA.md) | Hexagonal, Saga, Event-Driven, CQRS | ⭐⭐⭐⭐ |
| [02 Java & Spring](./español/02_JAVA_SPRING.md) | @Transactional, Vault, WebFlux, N+1, AOP | ⭐⭐⭐ |
| [03 Kafka](./español/03_KAFKA_MENSAJERIA.md) | Topics, DLT, Avro, Exactly-Once | ⭐⭐⭐⭐ |
| [03.1 Particionado](./español/03_1_KAFKA_PARTICIONADO.md) | Partition key, hot partitions, rebalancing | ⭐⭐⭐⭐ |
| [03.2 Tipos de mensajes](./español/03_2_KAFKA_TIPOS_DE_MENSAJES.md) 🆕 | Evento vs comando, SWIFT MT/MX, acks, commits, compactación | ⭐⭐⭐⭐ |
| [04 Idempotencia](./español/04_IDEMPOTENCIA.md) | Idempotency-Key, Redis SET NX, Outbox | ⭐⭐⭐⭐⭐ |
| [05 Resiliencia](./español/05_RESILIENCIA.md) | Circuit Breaker, Retry, Bulkhead, Timeout | ⭐⭐⭐⭐ |
| [06 Bases de datos](./español/06_BASES_DE_DATOS.md) | Índices, Flyway, Oracle vs MongoDB | ⭐⭐⭐ |
| [07 Seguridad](./español/07_SEGURIDAD.md) | OAuth2, mTLS, SWIFT, ISO 20022, XSD | ⭐⭐⭐⭐⭐ |
| [08 Rendimiento](./español/08_RENDIMIENTO.md) | Profiling, Redis cache, 10k TPS | ⭐⭐⭐⭐ |
| [09 Testing & DevOps](./español/09_TESTING_DEVOPS.md) | Testcontainers, Pact, Tracing, Rollback, Grafana | ⭐⭐⭐ |
| [10 Equipos](./español/10_EQUIPOS_METODOLOGIA.md) | Documentación, conflictos, deuda técnica | ⭐⭐ |
| [11 Escenarios](./español/11_ESCENARIOS_SITUACIONALES.md) | 12 situaciones reales con código | ⭐⭐⭐⭐⭐ |
| [12 Unix / Linux](./español/12_UNIX_LINUX.md) | Logs, procesos, red, Git | ⭐⭐ |
| [13 Angular](./español/13_ANGULAR.md) | Signals, componentes, interceptores, formularios | ⭐⭐⭐ |
| [14 AWS](./español/14_AWS.md) | IAM/IRSA, VPC, EKS, Aurora, S3 Object Lock, MSK, DR | ⭐⭐⭐⭐ |
| [14 Caché](./español/14_CACHE_Y_ANOTACIONES.md) | @Cacheable, @CachePut, @CacheEvict, TTL | ⭐⭐ |
| [15 Concurrencia](./español/15_CONCURRENCIA_HILOS.md) | synchronized/volatile/Atomic, pools, CompletableFuture, virtual threads | ⭐⭐⭐⭐ |
| [15.1 Preguntas concurrencia](./español/15_1_preguntas_entrevistas_concurrencias.md) | Contador, deadlock, ThreadLocal, ConcurrentHashMap | ⭐⭐⭐⭐ |
| [16 SDD Spec First](./español/16_SDD_SPEC_FIRST.md) | Spec Kit, CU/RN/CA, Given/When/Then, trazabilidad | ⭐⭐⭐ |
| [17 Java Core avanzado](./español/17_JAVA_CORE_AVANZADO.md) 🆕 | JVM/GC, memory leak, equals/hashCode, HashMap, BigDecimal, sealed | ⭐⭐⭐⭐ |
| [18 Spring & JPA avanzado](./español/18_SPRING_Y_JPA_AVANZADO.md) 🆕 | Proxy, trampas @Transactional, Lazy, auto-config, slices de test | ⭐⭐⭐⭐ |
| [19 SQL & transacciones](./español/19_SQL_Y_TRANSACCIONES.md) 🆕 | Aislamiento, window functions, ledger doble entrada, CAP | ⭐⭐⭐⭐ |
| [20 REST & HTTP](./español/20_REST_Y_HTTP.md) 🆕 | PUT/PATCH, 400/422/409, HATEOAS, cursor, gRPC, webhooks | ⭐⭐⭐ |
| [21 Diseño, DDD & dominio](./español/21_DISENO_DE_SISTEMAS_DDD_Y_DOMINIO_BANCA.md) 🆕 | Método de diseño, agregados, Event Sourcing, PSD2/PCI/AML, conciliación | ⭐⭐⭐⭐⭐ |
| [22 Docker & CI/CD](./español/22_DOCKER_Y_CICD.md) 🆕 | Multi-stage, JVM en contenedor, pipeline, canary, GitOps, DORA | ⭐⭐⭐ |
| [23 Comportamentales & Agile](./español/23_COMPORTAMENTALES_Y_AGILE.md) 🆕 | STAR, "no sé", Scrum/Kanban, code review, preguntas finales | ⭐⭐ |

---

## 💡 Cómo usar esta guía en la entrevista

### La estructura que funciona para CUALQUIER pregunta:
```
1. "El problema que esto resuelve es..."        ← demuestra que entiendes el porqué
2. "Mi implementación tiene estas partes..."    ← estructura técnica
3. "En producción lo detectaría con..."         ← métricas, logs, tracing
4. "El trade-off de esta solución es..."        ← diferencia a los senior
```

### Las palabras que debes mencionar en banca:
- **Consistencia eventual** vs **ACID** — cuándo cada uno
- **Idempotencia** — siempre que hablen de pagos
- **Exactly-once** — en cualquier pregunta de Kafka (solo real dentro de Kafka; fuera, at-least-once + idempotencia)
- **Compensación** — en transacciones distribuidas (Saga)
- **Ledger de doble entrada** y **conciliación** — cuando hablen de saldos
- **Trazabilidad** y **auditoría** — los auditores del banco son reales
- **Regulatorio** — PCI DSS, PSD2/SCA, GDPR, AML/KYC, Banco de España, SEPA compliance

---

## 📋 Checklist antes de la entrevista

### Conceptos que debes poder explicar con código:
- [ ] Diseñar un microservicio con arquitectura hexagonal
- [ ] Implementar Circuit Breaker con Resilience4j
- [ ] Explicar Saga con transacciones compensatorias
- [ ] Implementar idempotencia con Redis SET NX
- [ ] Configurar DLT en Kafka con retry y backoff
- [ ] Validar un mensaje XML contra un XSD
- [ ] Explicar la diferencia entre Optimistic y Pessimistic Locking
- [ ] Diseñar índices en una tabla con millones de filas
- [ ] Hacer rollback en Kubernetes
- [ ] Explicar Outbox Pattern + Debezium
- [ ] 🆕 Describir qué tipo de mensajes envías por Kafka (evento/comando/estado, key, headers, Avro)
- [ ] 🆕 Explicar por qué `@Transactional` no funciona en una self-invocation
- [ ] 🆕 Escribir en pizarra una query con `GROUP BY/HAVING` y una window function
- [ ] 🆕 Explicar dirty read, non-repeatable read, phantom y lost update
- [ ] 🆕 Usar `BigDecimal` correctamente para dinero
- [ ] 🆕 Diseñar en pizarra un sistema de transferencias (6 pasos)
- [ ] 🆕 Escribir un Dockerfile multi-stage y explicar canary vs blue/green

### Situaciones que debes poder razonar en voz alta:
- [ ] ¿Qué pasa si el microservicio B no responde?
- [ ] ¿Qué pasa si Kafka reenvía el mismo mensaje dos veces?
- [ ] ¿Qué pasa si el pod muere a mitad de un pago?
- [ ] ¿Cómo evitas que dos usuarios compren el último artículo?
- [ ] ¿Cómo manejas un Black Friday con 10x el tráfico habitual?
- [ ] 🆕 ¿Cómo modelas el saldo de una cuenta? (ledger inmutable)
- [ ] 🆕 ¿Cómo evitas que un cron se ejecute en 3 pods a la vez?
- [ ] 🆕 ¿Qué haces cuando no sabes la respuesta en una entrevista?

---

*Generado el 28/04/2026 — Ampliado el 23/10/2026 con los archivos 03.2 y 17-23 — Basado en vacante backend banca corporativa Java/Spring Boot*
