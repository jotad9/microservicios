# 📨 Kafka y Mensajería

> [← Volver al índice](./README.md)

---

## Glosario rápido

| Término | Qué es |
|---|---|
| **Topic** | Canal de mensajes en Kafka. Como una "cola" pero persistente y con múltiples consumidores |
| **Partición** | División de un topic. Garantiza orden dentro de ella. Permite paralelismo |
| **Consumer Group** | Conjunto de instancias que comparten el trabajo de consumir un topic |
| **Offset** | Posición del último mensaje leído. Kafka no borra mensajes hasta que expira el TTL |
| **DLT** | Dead Letter Topic — donde van los mensajes que fallaron todos los reintentos |
| **DLQ** | Dead Letter Queue — mismo concepto pero en RabbitMQ/SQS (Q = Queue en vez de Topic) |
| **Avro** | Formato binario de serialización. Más compacto que JSON (~60% menos) |
| **Schema Registry** | Servidor que almacena y valida los esquemas Avro de cada topic |

---

## Pregunta 11 — Exactly-Once Semantics en Kafka

### Los tres niveles de garantía:

| Garantía | Riesgo | Configuración |
|---|---|---|
| At-most-once | Pérdida de mensajes | `acks=0` |
| At-least-once | Mensajes duplicados | `acks=all` + reintentos |
| **Exactly-once** | **Sin pérdida ni duplicados** | **Transacciones Kafka + idempotencia** |

### Configuración del Producer con exactly-once:

```java
@Bean
public ProducerFactory<String, Object> producerFactory() {
    Map<String, Object> props = new HashMap<>();
    props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);         // Evita duplicados por reintento
    props.put(ProducerConfig.ACKS_CONFIG, "all");                      // Todos los replicas confirman
    props.put(ProducerConfig.TRANSACTIONAL_ID_CONFIG, "payment-tx-1"); // ID único por instancia
    props.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
    return new DefaultKafkaProducerFactory<>(props);
}
```

### Transacción Kafka (read-process-write atómico):

```java
@Transactional("kafkaTransactionManager")
public void processAndPublish(PaymentCommand command) {
    Payment payment = paymentService.process(command);
    // Todo o nada: si falla, no se publica nada en Kafka
    kafkaTemplate.send("payment-results", payment.getId().toString(),
        new PaymentProcessedEvent(payment));
}
```

---

## Pregunta 12 — ¿Qué pasa si el consumidor falla? DLT + Retry

### ¿Qué es el DLT?

```
Mensaje original → falla 4 veces → va al DLT (Dead Letter Topic)
                                         │
                                         ├─ Guardas en BD para auditoría
                                         ├─ Alertas al equipo on-call
                                         └─ UI de backoffice para reprocesar
```

> El DLT existe para no tener que elegir entre dos opciones malas:
> - **Ignorar el mensaje** → se pierde para siempre 💀
> - **Reintentar infinito** → bloquea toda la partición para el resto de mensajes 💀

### Configuración completa con backoff exponencial:

```java
@Bean
public DefaultErrorHandler errorHandler(KafkaTemplate<String, Object> template) {
    // El mensaje fallido va a "payment-events.DLT" automáticamente
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
        (record, ex) -> new TopicPartition(record.topic() + ".DLT", record.partition()));

    // Backoff exponencial: 1s → 2s → 4s → 8s
    ExponentialBackOffWithMaxRetries backoff = new ExponentialBackOffWithMaxRetries(4);
    backoff.setInitialInterval(1_000L);
    backoff.setMultiplier(2.0);
    backoff.setMaxInterval(30_000L);

    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backoff);

    // Errores de negocio: NO reintentar (el saldo no va a aparecer solo)
    handler.addNotRetryableExceptions(
        InvalidPaymentException.class,
        InsufficientFundsException.class
    );

    return handler;
}
```

### Consumer del DLT:

```java
@KafkaListener(topics = "payment-events.DLT", groupId = "dlt-processor")
public void processDlt(
    @Payload PaymentCommand command,
    @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
    @Header(KafkaHeaders.EXCEPTION_MESSAGE) String exceptionMessage
) {
    alertingService.sendAlert("DLT message received", topic, exceptionMessage);
    dltRepository.save(new DltRecord(command, exceptionMessage, Instant.now()));
    // Opcionalmente: reprocesar automáticamente tras X horas si era un fallo temporal
}
```

### ¿Qué pasa con los mensajes en el DLT si nadie los consume?

```
Se acumulan en el topic según la configuración de retención (retention.ms).
En banca se suele configurar retención larga (30 días) para poder reprocesarlos.
Si expiran → Kafka los borra automáticamente.
La decisión de reprocesar o descartar la toma el equipo de operaciones
según el tipo de error: ¿era transitorio (reintentable) o de negocio (no reintentable)?
```

---

## Pregunta 13 — Diseño de topics para notificaciones bancarias

```
bank.payments.v1          → PaymentCreated, PaymentSettled, PaymentFailed
bank.fraud.alerts.v1      → FraudDetected, TransactionBlocked
bank.accounts.v1          → BalanceUpdated, AccountBlocked
bank.notifications.v1     → Notificaciones listas para enviar
bank.audit.v1             → Stream de auditoría inmutable (retención: 7 años)

# DLTs (uno por topic)
bank.payments.v1.DLT
bank.fraud.alerts.v1.DLT
```

**Clave de particionado — siempre el accountId:**
```java
// Garantiza que todos los eventos de una misma cuenta van a la misma partición
// → preserva el ORDEN CAUSAL de los eventos de esa cuenta
kafkaTemplate.send("bank.payments.v1", payment.getAccountId().toString(), event);
```

**Retención diferenciada:**
```yaml
bank.audit.v1:
  retention.ms: 220752000000   # 7 años (requisito regulatorio)
bank.notifications.v1:
  retention.ms: 604800000      # 7 días (solo los recientes importan)
```

---

## Pregunta 14 — Avro + Schema Registry

**El problema sin Schema Registry:**
```json
// payment-service publica: { "currency": "EUR" }
// notification-service espera: { "ccy": "EUR" }
// → NullPointerException silencioso en producción ← peor tipo de bug
```

**Con Avro + Schema Registry:**

```json
{
  "type": "record",
  "name": "PaymentCreatedEvent",
  "namespace": "com.bank.payments",
  "fields": [
    {"name": "paymentId", "type": "string"},
    {"name": "accountId", "type": "string"},
    {"name": "amount",    "type": {"type": "bytes", "logicalType": "decimal", "precision": 18, "scale": 2}},
    {"name": "currency",  "type": "string"},
    {"name": "timestamp", "type": {"type": "long", "logicalType": "timestamp-millis"}}
  ]
}
```

```java
props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
props.put("schema.registry.url", "https://schema-registry.internal.bank.com");
// Compatibilidad FULL: nuevos consumers leen mensajes viejos Y consumers viejos leen mensajes nuevos
```

**Ventajas clave:**
- El build **falla en deploy** si el esquema es incompatible — no en producción.
- Avro es binario → ~60% menos tamaño que JSON.
- El registry rechaza automáticamente cambios incompatibles.

---

## Escenario — ¿Pueden dos pods procesar el mismo mensaje de Kafka?

```
Topic: order-events (6 particiones)
Pod 1 → particiones 0, 1, 2
Pod 2 → particiones 3, 4, 5
→ Kafka garantiza que cada partición es consumida por UN solo pod a la vez. ✅
```

**Pero SÍ puede ocurrir en estos casos:**

```
CASO 1 — Rebalance:
  Pod 1 tarda mucho → max.poll.interval.ms expira → Kafka cree que murió
  Kafka reasigna la partición al Pod 2
  Pod 1 termina y también commitea → mensaje procesado DOS VECES

CASO 2 — Pod muere después de procesar pero antes de commitear offset:
  Pod 1 procesa ✅ → muere antes de commitear ❌
  Kafka reenvía el mensaje al Pod 2 → procesado DOS VECES
```

**Solución: guard de idempotencia en el consumidor (ver [`04_IDEMPOTENCIA.md`](./04_IDEMPOTENCIA.md))**

```yaml
# Reducir probabilidad ajustando estos parámetros:
spring:
  kafka:
    consumer:
      max-poll-interval-ms: 300000  # 5 min máximo entre polls
      max-poll-records: 10          # Lotes pequeños → menos tiempo de procesamiento
```

