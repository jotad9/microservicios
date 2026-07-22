# 🏦 Guía de Entrevista — Backend Banca Corporativa
## Java / Spring Boot / Microservicios

> Preparación completa para una vacante de desarrollador backend en banca corporativa.
> Todo el contenido está basado en situaciones y preguntas reales de entrevistas técnicas con managers senior.

---

## 📂 Estructura de esta guía

```
entrevista/
├── README.md                          ← Estás aquí (índice general)
├── 01_ARQUITECTURA.md                 ← Diseño de microservicios, Saga, CQRS
├── 02_JAVA_SPRING.md                  ← Spring Boot, JPA, WebFlux, versioning
├── 03_KAFKA_MENSAJERIA.md             ← Kafka, DLT, Avro, Schema Registry
├── 04_IDEMPOTENCIA.md                 ← El tema más preguntado en banca
├── 05_RESILIENCIA.md                  ← Circuit Breaker, Retry, Bulkhead, Timeout
├── 06_BASES_DE_DATOS.md               ← Oracle, MongoDB, índices, migraciones
├── 07_SEGURIDAD.md                    ← OAuth2, mTLS, SWIFT/SEPA/ISO20022
├── 08_RENDIMIENTO.md                  ← Latencia, caching, profiling, 10k TPS
├── 09_TESTING_DEVOPS.md               ← Testcontainers, Pact, Tracing, Rollback, Grafana
├── 10_EQUIPOS_METODOLOGIA.md          ← Soft skills, deuda técnica, documentación
├── 11_ESCENARIOS_SITUACIONALES.md     ← "¿Qué pasaría si...?" — el examen real
├── 12_UNIX_LINUX.md                   ← Comandos esenciales, logs, procesos, red
└── 13_ANGULAR.md                      ← Angular 17-21, Signals, formularios, interceptores
```

---

## 🎯 ¿Por dónde empezar?

### Si tienes **poco tiempo** (1-2 horas):
Lee en este orden — son los temas que más aparecen:
1. [`11_ESCENARIOS_SITUACIONALES.md`](./11_ESCENARIOS_SITUACIONALES.md) — situaciones reales que te pondrán
2. [`04_IDEMPOTENCIA.md`](./04_IDEMPOTENCIA.md) — el tema estrella en banca
3. [`05_RESILIENCIA.md`](./05_RESILIENCIA.md) — Circuit Breaker es obligatorio
4. [`01_ARQUITECTURA.md`](./01_ARQUITECTURA.md) — Saga y diseño de microservicios

### Si tienes **un día**:
Lee todos los archivos en orden numérico (1 → 11).

### Para **repasar antes de la entrevista** (30 min):
Busca los bloques `💬 Para el entrevistador` en cada archivo — son los guiones listos para usar.

---

## 🗺️ Mapa de conceptos — qué cubre cada archivo

| Archivo | Conceptos clave | Dificultad |
|---|---|---|
| [01 Arquitectura](./01_ARQUITECTURA.md) | Hexagonal, Saga, Event-Driven, CQRS | ⭐⭐⭐⭐ |
| [02 Java & Spring](./02_JAVA_SPRING.md) | @Transactional, Vault, WebFlux, N+1 | ⭐⭐⭐ |
| [03 Kafka](./03_KAFKA_MENSAJERIA.md) | Topics, DLT, Avro, Exactly-Once | ⭐⭐⭐⭐ |
| [04 Idempotencia](./04_IDEMPOTENCIA.md) | Idempotency-Key, Redis SET NX, Outbox | ⭐⭐⭐⭐⭐ |
| [05 Resiliencia](./05_RESILIENCIA.md) | Circuit Breaker, Retry, Bulkhead, Timeout | ⭐⭐⭐⭐ |
| [06 Bases de datos](./06_BASES_DE_DATOS.md) | Índices, Flyway, Oracle vs MongoDB | ⭐⭐⭐ |
| [07 Seguridad](./07_SEGURIDAD.md) | OAuth2, mTLS, SWIFT, ISO 20022, XSD | ⭐⭐⭐⭐⭐ |
| [08 Rendimiento](./08_RENDIMIENTO.md) | Profiling, Redis cache, 10k TPS | ⭐⭐⭐⭐ |
| [09 Testing & DevOps](./09_TESTING_DEVOPS.md) | Testcontainers, Pact, Tracing, Rollback, Grafana | ⭐⭐⭐ |
| [10 Equipos](./10_EQUIPOS_METODOLOGIA.md) | Documentación, conflictos, deuda técnica | ⭐⭐ |
| [11 Escenarios](./11_ESCENARIOS_SITUACIONALES.md) | 12 situaciones reales con código | ⭐⭐⭐⭐⭐ |
| [12 Unix / Linux](./12_UNIX_LINUX.md) | Logs, procesos, red, permisos, scripts | ⭐⭐ |
| [13 Angular](./13_ANGULAR.md) | Signals, componentes, interceptores, formularios | ⭐⭐⭐ |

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
- **Exactly-once** — en cualquier pregunta de Kafka
- **Compensación** — en transacciones distribuidas (Saga)
- **Trazabilidad** y **auditoría** — los auditores del banco son reales
- **Regulatorio** — PCI DSS, Banco de España, SEPA compliance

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

### Situaciones que debes poder razonar en voz alta:
- [ ] ¿Qué pasa si el microservicio B no responde?
- [ ] ¿Qué pasa si Kafka reenvía el mismo mensaje dos veces?
- [ ] ¿Qué pasa si el pod muere a mitad de un pago?
- [ ] ¿Cómo evitas que dos usuarios compren el último artículo?
- [ ] ¿Cómo manejas un Black Friday con 10x el tráfico habitual?

---

*Generado el 28/04/2026 — Basado en vacante backend banca corporativa Java/Spring Boot*

