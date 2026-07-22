# 🗄️ Bases de Datos

> [← Volver al índice](./README.md)

---

## Pregunta 15 — Oracle + MongoDB: ¿cómo mantienes integridad referencial?

**La realidad:** No existe integridad referencial nativa entre dos BDs distintas. La solución es arquitectural.

```
Oracle  → Datos financieros críticos (ACID, fuente de verdad)
MongoDB → Datos de contexto/analítica (flexible, alta lectura)
El ID compartido es el contrato entre ambos mundos.
```

**Estrategia 1 — ID compartido:**
```java
UUID transactionId = UUID.randomUUID();
transactionRepository.save(new Transaction(transactionId, amount, accountId));  // Oracle
behaviorRepository.save(new UserBehaviorDocument(transactionId, deviceId, geoLocation)); // MongoDB
```

**Estrategia 2 — Kafka como buffer (consistencia eventual):**
```java
@Transactional
public void recordTransaction(TransactionRequest req) {
    Transaction tx = oracleRepo.save(new Transaction(req));  // ACID garantizado
    kafkaTemplate.send("transactions-for-analytics",
        new TransactionAnalyticsEvent(tx.getId(), req.getDeviceInfo())); // MongoDB async
}

@KafkaListener(topics = "transactions-for-analytics")
public void syncToMongo(TransactionAnalyticsEvent event) {
    mongoRepo.save(UserBehaviorDocument.from(event));
}
```

**Reconciliación nocturna:**
```java
@Scheduled(cron = "0 2 * * *")
public void reconcile() {
    Set<UUID> oracleIds = transactionRepo.findIdsSince(yesterday());
    Set<UUID> mongoIds = behaviorRepo.findIdsSince(yesterday());
    Sets.difference(oracleIds, mongoIds)
        .forEach(id -> alertingService.report("Missing in Mongo", id));
}
```

---

## Pregunta 16 — Indexado en tabla con 500M de filas

**Índice compuesto (Oracle / PostgreSQL):**
```sql
-- Orden importa: primero el campo que filtra más (mayor cardinalidad)
CREATE INDEX idx_tx_iban_date ON transactions (iban, transaction_date DESC)
    TABLESPACE idx_tablespace;

-- Partial index: solo las filas relevantes para auditoría
CREATE INDEX idx_tx_status_date ON transactions (status, transaction_date DESC)
    WHERE status IN ('PENDING', 'FAILED');

-- Para búsqueda por referencia SWIFT/SEPA
CREATE INDEX idx_tx_external_ref ON transactions (external_reference)
    WHERE external_reference IS NOT NULL;
```

**Particionado de tabla — imprescindible con 500M+ filas:**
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

**Oracle — bitmap para baja cardinalidad:**
```sql
-- status solo tiene ~5 valores: bitmap es más eficiente que B-tree
CREATE BITMAP INDEX idx_tx_status_bitmap ON transactions (status);
```

**Reglas generales:**
- Columnas en `WHERE` → en el índice
- Columnas en `ORDER BY` → al final del índice compuesto
- Evitar índices en columnas que se actualizan frecuentemente
- Revisar execution plans con `EXPLAIN ANALYZE` antes de cada release

---

## Pregunta 17 — Migraciones sin downtime con Flyway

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
└── V3__add_index_iban_date.sql
```

**Técnica Expand-Contract para zero-downtime:**

```
FASE 1 — EXPAND (deploy con BD compatible v1 y v2):
  ALTER TABLE transactions ADD COLUMN fee NUMERIC(10,2);  ← nullable, retrocompatible
  La v2 escribe en fee. La v1 la ignora.

FASE 2 — MIGRATE (background, sin bloquear tabla):
  UPDATE transactions SET fee = 0 WHERE fee IS NULL;
  (en lotes de 1000 rows para no bloquear)

FASE 3 — CONTRACT (una vez v1 retirado):
  ALTER TABLE transactions ALTER COLUMN fee SET NOT NULL;
```

```java
@Bean
public FlywayMigrationStrategy flywayStrategy() {
    return flyway -> {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            flyway.migrate();  // Solo migrate en prod, NUNCA repair automático
        } else {
            flyway.repair();
            flyway.migrate();
        }
    };
}
```

---

## Pregunta 18 — ¿Cuándo MongoDB en lugar de PostgreSQL en banca?

**MongoDB SÍ cuando:**

| Caso | Motivo |
|---|---|
| Documentos de configuración de productos | Estructura variable por producto |
| Logs de auditoría (append-only) | Documentos ricos, sin updates |
| Perfiles de usuario para personalización | Esquema flexible |
| KYC documents (onboarding) | JSON variables por país |

**MongoDB NO cuando:**
- Transacciones financieras con saldo → necesitas ACID fuerte
- Cálculos de intereses, liquidaciones, asientos contables
- Cualquier cosa que un auditor deba cuadrar a céntimo

**Trazabilidad en MongoDB para auditores:**
```javascript
// Colección inmutable: solo inserts, nunca updates
db.audit_events.insertOne({
    entityType: "PAYMENT",
    entityId: "pay_123",
    action: "STATUS_CHANGE",
    previousValue: { status: "PENDING" },
    newValue: { status: "SETTLED" },
    performedBy: "system:settlement-service",
    timestamp: ISODate("2026-04-28T10:30:00Z"),
    correlationId: "saga_456"
});
// → trazabilidad total sin modificar datos históricos
```

---

## Concurrencia — Optimistic vs Pessimistic Locking

**Escenario:** Dos usuarios compran el último artículo al mismo tiempo.

### Optimistic Locking (para baja contención):

```java
@Entity
public class Item {
    @Version
    private Long version;   // JPA añade columna "version" en BD
}

public void decreaseStock(String itemId, int quantity) {
    Item item = itemRepo.findById(itemId).get();
    if (item.getStock() < quantity) throw new InsufficientStockException();
    item.setStock(item.getStock() - quantity);
    itemRepo.save(item);
    // JPA genera: UPDATE items SET stock=0, version=6 WHERE id=? AND version=5
    // Thread B intenta WHERE version=5 → ya no existe → OptimisticLockException
}
```

### Pessimistic Locking (para alta contención):

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)  // SELECT ... FOR UPDATE
@Query("SELECT i FROM Item i WHERE i.id = :id")
Optional<Item> findByIdWithLock(@Param("id") String id);

// Thread A adquiere el lock → Thread B espera bloqueado
// Thread A procesa y libera → Thread B lee stock ya actualizado → rechaza si es 0
```

| | Optimistic | Pessimistic |
|---|---|---|
| **Conflictos raros** | ✅ Ideal | ❌ Overhead innecesario |
| **Conflictos frecuentes** (flash sales) | ❌ Muchos rollbacks | ✅ Garantía total |
| **Escalabilidad** | ✅ No bloquea | ❌ Cuellos de botella |

---

## 🍃 MongoDB — Guía de supervivencia para la entrevista

> *Nunca lo has usado pero te van a preguntar. Esto es todo lo que necesitas saber para no quedarte en blanco.*

---

### 🔑 La diferencia mental más importante

```
SQL (Oracle/PostgreSQL):          MongoDB:
─────────────────────────         ─────────────────────────
Base de datos                  →  Base de datos
Tabla                          →  Colección (Collection)
Fila                           →  Documento (Document)
Columna                        →  Campo (Field)
JOIN entre tablas              →  Documentos embebidos o $lookup
Esquema fijo (ALTER TABLE)     →  Esquema flexible (cada doc puede ser diferente)
SELECT * FROM pagos WHERE...   →  db.pagos.find({...})
```

**¿Por qué "flexible"?** En una tabla SQL todos los registros tienen las mismas columnas. En MongoDB cada documento puede tener campos distintos:

```javascript
// Documento 1 — cliente español
{ _id: "cust_1", nombre: "Ana", nif: "12345678A", iban: "ES91..." }

// Documento 2 — cliente alemán (tiene otros campos legales)
{ _id: "cust_2", nombre: "Hans", steuerId: "DE123456789", iban: "DE89..." }

// En SQL necesitarías columnas nullable o una tabla de "campos extra"
// En MongoDB simplemente añades los campos que necesitas → sin ALTER TABLE
```

---

### 📄 Qué es un Documento

Es un JSON (internamente BSON — Binary JSON). Eso es todo.

```javascript
{
  "_id": "pay_abc123",           // ← ID único (como PRIMARY KEY, lo genera MongoDB)
  "amount": 500.00,
  "currency": "EUR",
  "status": "SETTLED",
  "createdAt": ISODate("2026-04-28T10:30:00Z"),
  "debtor": {                    // ← objeto embebido (no hay JOIN, está todo aquí)
    "iban": "ES91 2100 0418...",
    "name": "Ana García"
  },
  "creditor": {
    "iban": "DE89 3704 0044...",
    "name": "Hans Müller"
  },
  "metadata": {                  // ← puede tener campos que otros documentos no tienen
    "deviceId": "mobile_xyz",
    "ipAddress": "192.168.1.1"
  }
}
```

---

### 🔍 Operaciones básicas — lo que debes reconocer

```javascript
// SELECT * FROM pagos WHERE status = 'PENDING'
db.pagos.find({ status: "PENDING" })

// SELECT * FROM pagos WHERE amount > 100 AND currency = 'EUR'
db.pagos.find({ amount: { $gt: 100 }, currency: "EUR" })

// SELECT TOP 10 * FROM pagos ORDER BY createdAt DESC
db.pagos.find().sort({ createdAt: -1 }).limit(10)

// INSERT INTO pagos VALUES (...)
db.pagos.insertOne({ amount: 500, currency: "EUR", status: "PENDING" })

// UPDATE pagos SET status = 'SETTLED' WHERE _id = 'pay_123'
db.pagos.updateOne(
  { _id: "pay_123" },
  { $set: { status: "SETTLED", settledAt: new Date() } }
)

// DELETE FROM pagos WHERE status = 'CANCELLED' AND createdAt < '2024-01-01'
db.pagos.deleteMany({ status: "CANCELLED", createdAt: { $lt: ISODate("2024-01-01") } })
```

---

### 🆚 Embeber vs Referenciar — la pregunta trampa

En SQL siempre usas FK y JOIN. En MongoDB tienes que elegir:

**Opción A — Embeber (meter el subdocumento dentro):**
```javascript
// El pedido lleva la dirección DENTRO
{
  "_id": "order_1",
  "total": 250,
  "shippingAddress": {           // ← embebido
    "street": "Calle Mayor 1",
    "city": "Madrid",
    "zip": "28001"
  }
}
```
✅ Una sola consulta trae todo — muy rápido  
❌ Si la dirección cambia, hay que actualizar todos los pedidos que la tienen

**Opción B — Referenciar (como FK en SQL):**
```javascript
// El pedido guarda solo el ID del cliente
{
  "_id": "order_1",
  "total": 250,
  "customerId": "cust_abc"       // ← referencia (como FK)
}

// Para obtener el cliente necesitas una segunda consulta o $lookup
```
✅ No duplicas datos — un cambio en el cliente se refleja en todos  
❌ Necesitas dos consultas o un `$lookup` (parecido al JOIN)

**Regla para la entrevista:**
```
¿Los datos se leen juntos siempre?    → Embeber
¿Los datos cambian independientemente? → Referenciar
¿La sub-colección puede crecer sin límite? → Referenciar (un doc tiene límite de 16MB)
```

---

### 🏗️ Cómo se usa en Spring Boot (Spring Data MongoDB)

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-mongodb</artifactId>
</dependency>
```

```properties
spring.data.mongodb.uri=mongodb://localhost:27017/banking
```

```java
// El "documento" — equivalente a @Entity en JPA
@Document(collection = "audit_events")   // ← nombre de la colección
public class AuditEvent {

    @Id
    private String id;                   // ← MongoDB genera un ObjectId si es null

    private String entityType;           // "PAYMENT", "ACCOUNT"
    private String entityId;
    private String action;
    private Object previousValue;        // ← campo flexible, puede ser cualquier cosa
    private Object newValue;
    private Instant timestamp;
}

// El "repositorio" — equivalente a JpaRepository
public interface AuditEventRepository extends MongoRepository<AuditEvent, String> {

    // Spring Data genera la query automáticamente por el nombre del método:
    List<AuditEvent> findByEntityIdOrderByTimestampDesc(String entityId);

    // Para queries más complejas:
    @Query("{ 'entityType': ?0, 'timestamp': { $gte: ?1, $lte: ?2 } }")
    List<AuditEvent> findByTypeAndDateRange(String type, Instant from, Instant to);
}

// El "servicio" — igual que siempre
@Service
public class AuditService {
    private final AuditEventRepository repo;

    public void record(String entityType, String entityId, String action,
                       Object prev, Object next) {
        repo.save(AuditEvent.builder()
            .entityType(entityType)
            .entityId(entityId)
            .action(action)
            .previousValue(prev)
            .newValue(next)
            .timestamp(Instant.now())
            .build());
    }
}
```

---

### 🔎 Índices en MongoDB

Igual que en SQL, sin índice hace un "full collection scan" (lee todos los documentos).

```javascript
// Índice simple — como CREATE INDEX
db.pagos.createIndex({ status: 1 })         // 1 = ascendente, -1 = descendente

// Índice compuesto — para queries que filtran por varios campos
db.pagos.createIndex({ status: 1, createdAt: -1 })

// Índice TTL — MongoDB borra automáticamente los documentos pasado X tiempo
// Perfecto para logs de sesión, tokens temporales, caché
db.sessions.createIndex(
  { createdAt: 1 },
  { expireAfterSeconds: 86400 }   // borra documentos con más de 24h
)
```

En Spring Boot con anotaciones:
```java
@Document(collection = "sessions")
@CompoundIndex(def = "{'userId': 1, 'createdAt': -1}")  // índice compuesto
public class UserSession {
    @Id private String id;
    private String userId;

    @Indexed(expireAfterSeconds = 86400)    // TTL index — se borra solo
    private Date createdAt;
}
```

---

### ⚠️ Transacciones en MongoDB — lo que hay que saber

**Mito:** "MongoDB no tiene transacciones"
**Realidad:** Desde MongoDB 4.0 sí tiene transacciones multi-documento, pero con matices.

```javascript
// Transacción multi-documento (desde v4.0)
session.startTransaction();
try {
    db.accounts.updateOne({ _id: "A" }, { $inc: { balance: -500 } }, { session });
    db.accounts.updateOne({ _id: "B" }, { $inc: { balance: +500 } }, { session });
    session.commitTransaction();
} catch(e) {
    session.abortTransaction();  // rollback
}
```

**Pero:** las transacciones en MongoDB son más lentas que en Oracle/PostgreSQL y están diseñadas para casos puntuales, no para el flujo normal. Por eso en banca usas Oracle para lo financiero crítico y MongoDB para lo complementario.

```
Regla para la entrevista:
  Operación financiera (débito/crédito) → Oracle/PostgreSQL (ACID nativo, rápido)
  Auditoría, logs, perfiles, contexto   → MongoDB (flexible, escala mejor en lectura)
```

---

### 🚫 Errores que NO debes cometer al hablar de MongoDB

| Lo que NO debes decir | Lo correcto |
|---|---|
| "MongoDB no tiene índices" | Sí tiene, son fundamentales |
| "MongoDB no tiene transacciones" | Tiene desde v4.0, aunque con limitaciones |
| "En MongoDB no hay esquema, es un caos" | Hay schema validation si lo configuras, y en Spring Boot el `@Document` lo define |
| "MongoDB es para Big Data" | Es para datos flexibles/documentales, no específicamente Big Data |
| "Es mejor que SQL siempre" | Cada uno para su caso: MongoDB no reemplaza Oracle en finanzas |

---

### 📌 Resumen para decirle al entrevistador

> *"Con MongoDB trabajo principalmente con Spring Data MongoDB: defino los documentos con `@Document`, uso `MongoRepository` para las operaciones básicas y `@Query` para queries más complejas. La decisión clave es cuándo embeber vs referenciar —embebo cuando los datos se leen siempre juntos y referencio cuando cambian independientemente. En el contexto bancario lo uso para datos complementarios como auditoría, perfiles KYC o logs de comportamiento, donde el esquema flexible aporta valor, mientras que los datos financieros con ACID estricto van a Oracle o PostgreSQL. Para observabilidad en producción reviso los índices con `explain()` cuando hay queries lentas, igual que con `EXPLAIN ANALYZE` en SQL."*
