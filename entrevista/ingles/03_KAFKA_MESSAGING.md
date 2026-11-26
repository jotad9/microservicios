# 📨 Kafka and Messaging

> [← Back to index](./README.md)

---

## Quick glossary

| Term | What it is |
|---|---|
| **Topic** | Message channel in Kafka. Like a "queue" but persistent and with multiple consumers |
| **Partition** | Division of a topic. Guarantees order within it. Enables parallelism |
| **Consumer Group** | Set of instances that share the work of consuming a topic |
| **Offset** | Position of the last message read. Kafka doesn't delete messages until the TTL expires |
| **DLT** | Dead Letter Topic — where messages that failed all retries end up |
| **DLQ** | Dead Letter Queue — same concept but in RabbitMQ/SQS (Q = Queue instead of Topic) |
| **Avro** | Binary serialization format. More compact than JSON (~60% smaller) |
| **Schema Registry** | Server that stores and validates the Avro schemas for each topic |

---

## Question 11 — Exactly-Once Semantics in Kafka

### The three levels of guarantee:

| Guarantee | Risk | Configuration |
|---|---|---|
| At-most-once | Message loss | `acks=0` |
| At-least-once | Duplicate messages | `acks=all` + retries |
| **Exactly-once** | **No loss, no duplicates** | **Kafka transactions + idempotency** |

### Producer configuration with exactly-once:

```java
@Bean
public ProducerFactory<String, Object> producerFactory() {
    Map<String, Object> props = new HashMap<>();
    props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);         // Avoids duplicates from retries
    props.put(ProducerConfig.ACKS_CONFIG, "all");                      // All replicas confirm
    props.put(ProducerConfig.TRANSACTIONAL_ID_CONFIG, "payment-tx-1"); // Unique ID per instance
    props.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
    return new DefaultKafkaProducerFactory<>(props);
}
```

### Kafka transaction (atomic read-process-write):

```java
@Transactional("kafkaTransactionManager")
public void processAndPublish(PaymentCommand command) {
    Payment payment = paymentService.process(command);
    // All or nothing: if it fails, nothing gets published to Kafka
    kafkaTemplate.send("payment-results", payment.getId().toString(),
        new PaymentProcessedEvent(payment));
}
```

---

## Question 12 — What happens if the consumer fails? DLT + Retry

### What is the DLT?

```
Original message → fails 4 times → goes to the DLT (Dead Letter Topic)
                                         │
                                         ├─ Store in DB for audit
                                         ├─ Alerts to the on-call team
                                         └─ Backoffice UI to reprocess
```

> The DLT exists so you don't have to choose between two bad options:
> - **Ignore the message** → lost forever 💀
> - **Retry infinitely** → blocks the whole partition for the rest of the messages 💀

### Full configuration with exponential backoff:

```java
@Bean
public DefaultErrorHandler errorHandler(KafkaTemplate<String, Object> template) {
    // The failed message goes to "payment-events.DLT" automatically
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
        (record, ex) -> new TopicPartition(record.topic() + ".DLT", record.partition()));

    // Exponential backoff: 1s → 2s → 4s → 8s
    ExponentialBackOffWithMaxRetries backoff = new ExponentialBackOffWithMaxRetries(4);
    backoff.setInitialInterval(1_000L);
    backoff.setMultiplier(2.0);
    backoff.setMaxInterval(30_000L);

    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backoff);

    // Business errors: do NOT retry (the balance isn't going to appear on its own)
    handler.addNotRetryableExceptions(
        InvalidPaymentException.class,
        InsufficientFundsException.class
    );

    return handler;
}
```

### DLT consumer:

```java
@KafkaListener(topics = "payment-events.DLT", groupId = "dlt-processor")
public void processDlt(
    @Payload PaymentCommand command,
    @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
    @Header(KafkaHeaders.EXCEPTION_MESSAGE) String exceptionMessage
) {
    alertingService.sendAlert("DLT message received", topic, exceptionMessage);
    dltRepository.save(new DltRecord(command, exceptionMessage, Instant.now()));
    // Optionally: automatically reprocess after X hours if it was a transient failure
}
```

### What happens to messages in the DLT if nobody consumes them?

```
They accumulate in the topic according to the retention configuration (retention.ms).
In banking, long retention (30 days) is usually configured so they can be reprocessed.
If they expire → Kafka deletes them automatically.
The decision to reprocess or discard is made by the operations team
based on the error type: was it transient (retryable) or business-related (non-retryable)?
```

---

## Question 13 — Topic design for banking notifications

```
bank.payments.v1          → PaymentCreated, PaymentSettled, PaymentFailed
bank.fraud.alerts.v1      → FraudDetected, TransactionBlocked
bank.accounts.v1          → BalanceUpdated, AccountBlocked
bank.notifications.v1     → Notifications ready to send
bank.audit.v1             → Immutable audit stream (retention: 7 years)

# DLTs (one per topic)
bank.payments.v1.DLT
bank.fraud.alerts.v1.DLT
```

**Partition key — always the accountId:**
```java
// Guarantees all events for the same account go to the same partition
// → preserves the CAUSAL ORDER of that account's events
kafkaTemplate.send("bank.payments.v1", payment.getAccountId().toString(), event);
```

**Differentiated retention:**
```yaml
bank.audit.v1:
  retention.ms: 220752000000   # 7 years (regulatory requirement)
bank.notifications.v1:
  retention.ms: 604800000      # 7 days (only recent ones matter)
```

---

## Question 14 — Avro + Schema Registry

**The problem without Schema Registry:**
```json
// payment-service publishes: { "currency": "EUR" }
// notification-service expects: { "ccy": "EUR" }
// → Silent NullPointerException in production ← the worst kind of bug
```

**With Avro + Schema Registry:**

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
// FULL compatibility: new consumers read old messages AND old consumers read new messages
```

**Key advantages:**
- The build **fails at deploy time** if the schema is incompatible — not in production.
- Avro is binary → ~60% smaller than JSON.
- The registry automatically rejects incompatible changes.

---

## Scenario — Can two pods process the same Kafka message?

```
Topic: order-events (6 partitions)
Pod 1 → partitions 0, 1, 2
Pod 2 → partitions 3, 4, 5
→ Kafka guarantees each partition is consumed by only ONE pod at a time. ✅
```

**But it CAN happen in these cases:**

```
CASE 1 — Rebalance:
  Pod 1 takes too long → max.poll.interval.ms expires → Kafka thinks it died
  Kafka reassigns the partition to Pod 2
  Pod 1 finishes and also commits → message processed TWICE

CASE 2 — Pod dies after processing but before committing the offset:
  Pod 1 processes ✅ → dies before committing ❌
  Kafka redelivers the message to Pod 2 → processed TWICE
```

**Solution: idempotency guard in the consumer (see [`04_IDEMPOTENCY.md`](./04_IDEMPOTENCY.md))**

```yaml
# Reduce probability by tuning these parameters:
spring:
  kafka:
    consumer:
      max-poll-interval-ms: 300000  # 5 min max between polls
      max-poll-records: 10          # Small batches → less processing time
```
