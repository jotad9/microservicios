# 🔀 Particionado en Kafka — La pieza que separa a un senior de un junior

> [← Volver al índice](./README.md)
>
> ⚠️ **Por qué existe este archivo:** `03_KAFKA_MENSAJERIA.md` menciona las particiones
> de pasada (definición + un ejemplo de partition key). Pero en una entrevista senior
> te van a preguntar: "¿cuántas particiones pondrías?", "¿qué pasa si aumentas las
> particiones de un topic en producción?", "¿qué es una hot partition y cómo la evitas?".
> Este archivo cubre exactamente eso.

---

## 1️⃣ Qué es realmente una partición (más allá de la definición de libro)

```
Un TOPIC no es una cosa física — es una abstracción compuesta de N particiones.
Cada PARTICIÓN es un log ordenado, append-only, físicamente almacenado en disco
en uno de los brokers del cluster.

topic: bank.payments.v1  (3 particiones)

┌─────────────── Partición 0 ───────────────┐
│ offset 0 │ offset 1 │ offset 2 │ offset 3 │ ...  → orden GARANTIZADO dentro de ella
└─────────────────────────────────────────────┘

┌─────────────── Partición 1 ───────────────┐
│ offset 0 │ offset 1 │ offset 2 │          │ ...  → orden GARANTIZADO dentro de ella
└─────────────────────────────────────────────┘

┌─────────────── Partición 2 ───────────────┐
│ offset 0 │ offset 1 │                     │ ...  → orden GARANTIZADO dentro de ella
└─────────────────────────────────────────────┘

Kafka NO garantiza orden ENTRE particiones distintas. Solo DENTRO de cada una.
```

**La consecuencia práctica más importante (pregunta de entrevista directa):**

> *"Kafka no garantiza orden global en el topic, garantiza orden POR PARTICIÓN.
> Si necesito que los eventos de una misma cuenta bancaria se procesen en orden
> (ej: `PaymentCreated` antes que `PaymentSettled`), debo asegurarme de que ambos
> eventos vayan a la MISMA partición — eso se controla con la partition key."*

---

## 2️⃣ ¿Cómo decide Kafka a qué partición va un mensaje?

### El Partitioner por defecto

```java
// Cuando envías un mensaje CON key:
kafkaTemplate.send("bank.payments.v1", accountId, event);
//                                      ^^^^^^^^^ esto es la KEY

// Fórmula del partitioner por defecto (desde Kafka 2.4+, "sticky partitioner"):
partition = murmur2_hash(key) % numeroDeParticiones

// Esto es DETERMINISTA: la MISMA key SIEMPRE va a la MISMA partición
// (mientras el número de particiones no cambie — ver sección 6)
```

### Los 3 escenarios de envío

```java
// ═══════════════════════════════════════════════════════════
// ESCENARIO 1: Con KEY explícita (lo normal en banca)
// ═══════════════════════════════════════════════════════════
kafkaTemplate.send("bank.payments.v1", payment.getAccountId(), event);
// → hash(accountId) % numParticiones → SIEMPRE la misma partición para esa cuenta
// → orden GARANTIZADO para esa cuenta

// ═══════════════════════════════════════════════════════════
// ESCENARIO 2: SIN key (null) — round-robin / sticky
// ═══════════════════════════════════════════════════════════
kafkaTemplate.send("bank.audit.v1", event);  // sin key
// → Kafka reparte en round-robin (o "sticky": llena un batch en una partición 
//   antes de saltar a la siguiente, para eficiencia de red)
// → SIN garantía de orden entre mensajes
// → Máximo paralelismo, pero pierdes orden

// ═══════════════════════════════════════════════════════════
// ESCENARIO 3: Partición EXPLÍCITA (raro, pero lo preguntan)
// ═══════════════════════════════════════════════════════════
kafkaTemplate.send("bank.payments.v1", 2, accountId, event);  // fuerza partición 2
// → Tú decides manualmente, saltándote el hash
// → Casi nunca se usa salvo casos muy específicos (ej: reprocesar un DLT 
//   manteniendo la partición original)
```

### Custom Partitioner (nivel senior — a veces lo preguntan)

```java
// Si la lógica de negocio necesita una regla de particionado distinta al hash simple
public class PriorityAwarePartitioner implements Partitioner {
    
    @Override
    public int partition(String topic, Object key, byte[] keyBytes,
                          Object value, byte[] valueBytes, Cluster cluster) {
        
        PaymentEvent event = (PaymentEvent) value;
        int numPartitions = cluster.partitionCountForTopic(topic);
        
        // Ejemplo: pagos de alta prioridad SIEMPRE a la partición 0
        // (para que un consumer dedicado los procese más rápido)
        if (event.isHighPriority()) {
            return 0;
        }
        
        // El resto, reparto normal por hash de accountId
        return Math.abs(event.getAccountId().hashCode()) % (numPartitions - 1) + 1;
    }
}
```

```yaml
# Configurarlo en el producer
spring:
  kafka:
    producer:
      properties:
        partitioner.class: com.bank.payments.PriorityAwarePartitioner
```

> 💬 **Para el entrevistador:** *"El 95% de las veces el partitioner por defecto con una
> key bien elegida es suficiente. Solo escribiría un Partitioner custom si tuviera una
> regla de negocio real que lo justifique, como aislar tráfico prioritario en
> particiones dedicadas."*

---

## 3️⃣ Cómo elegir la PARTITION KEY (la decisión más importante)

### La pregunta que debes hacerte SIEMPRE

> *"¿Qué conjunto de eventos NECESITAN estar en orden entre sí?"*
> Esa es tu partition key.

### Ejemplos reales en banca

```java
// ✅ CORRECTO: eventos de la MISMA cuenta deben ir en orden
// (PaymentCreated → PaymentSettled → PaymentNotified, en ese orden)
kafkaTemplate.send("bank.payments.v1", payment.getAccountId(), event);

// ✅ CORRECTO: eventos de fraude de un mismo cliente en orden
// (para que el motor de riesgo vea la secuencia real de acciones)
kafkaTemplate.send("bank.fraud.alerts.v1", customerId, fraudEvent);

// ❌ INCORRECTO: usar el paymentId como key cuando necesitas orden POR CUENTA
kafkaTemplate.send("bank.payments.v1", payment.getPaymentId(), event);
// → cada pago (aunque sea de la misma cuenta) puede ir a una partición DISTINTA
// → dos pagos de la misma cuenta pueden procesarse en DESORDEN
// → si el pago 2 se procesa antes que el pago 1, el saldo puede calcularse mal

// ❌ INCORRECTO: usar timestamp como key
kafkaTemplate.send("bank.payments.v1", event.getTimestamp().toString(), event);
// → timestamps son casi únicos → básicamente equivale a NO tener key
// → pierdes la garantía de orden que buscabas
```

### Tabla de decisión rápida

| Necesitas orden por... | Partition key |
|---|---|
| Cuenta bancaria | `accountId` |
| Cliente | `customerId` |
| Tarjeta | `cardId` |
| Sesión de usuario | `sessionId` |
| Nada (solo velocidad) | `null` (round-robin) |

---

## 4️⃣ El problema de las HOT PARTITIONS (muy preguntado en senior)

### Qué es y por qué ocurre

```
Si eliges una key con distribución DESIGUAL, algunas particiones reciben
MUCHO más tráfico que otras → esa partición se convierte en un cuello de botella

Ejemplo real: un banco con 3 particiones, particiona por "bankBranchId" (sucursal)

Partición 0 (sucursal Madrid Centro)     → 80% del tráfico  🔥 HOT PARTITION
Partición 1 (sucursal Toledo)            → 15% del tráfico
Partición 2 (sucursal Cuenca)            → 5% del tráfico

El consumer de la Partición 0 está saturado, mientras los otros 2 están ociosos.
Aumentar el número de consumers NO ayuda — solo hay 1 consumer por partición
como máximo dentro de un consumer group.
```

### Cómo detectarlo en producción

```bash
# Métrica clave: lag por partición (no solo el lag total del consumer group)
kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
  --group payment-processor --describe

# Output revelador:
# PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG
# 0          1200            50000           48800   ← 🔥 HOT
# 1          9800            10200           400
# 2          9950            10100           150
```

### Soluciones

```java
// ✅ SOLUCIÓN 1: elige una key con distribución más uniforme
// En lugar de bankBranchId (desigual), usa accountId (mucho más uniforme)

// ✅ SOLUCIÓN 2: "salting" — añadir un sufijo aleatorio a la key
// (SOLO si no necesitas orden estricto, porque rompe el orden total)
String saltedKey = accountId + "_" + (accountId.hashCode() % 10);
kafkaTemplate.send(topic, saltedKey, event);
// → reparte una cuenta "caliente" en 10 sub-particiones distintas
// → PERO pierdes el orden garantizado para esa cuenta (trade-off)

// ✅ SOLUCIÓN 3 (la más usada en banca): aumentar particiones + 
//    combinarlo con una key de mejor distribución desde el diseño inicial
```

> 💬 **Para el entrevistador:** *"Una hot partition ocurre cuando la key elegida no
> distribuye uniformemente el tráfico. Lo detecto mirando el lag POR PARTICIÓN, no solo
> el lag total del consumer group, porque el lag total puede parecer sano mientras una
> partición está totalmente saturada. La solución de fondo es elegir mejor la key desde
> el diseño; el salting es un parche que sacrifica orden."*

---

## 5️⃣ ¿Cuántas particiones debería tener un topic? (la pregunta del millón)

### No hay un número mágico, pero hay una fórmula de partida

```
particiones_necesarias = max(
    throughput_objetivo / throughput_por_partición_producer,
    throughput_objetivo / throughput_por_partición_consumer
)

Ejemplo real:
- Necesito procesar 10.000 mensajes/segundo
- Un consumer puede procesar ~1.000 mensajes/segundo (con su lógica de negocio)
- particiones_necesarias = 10.000 / 1.000 = 10 particiones MÍNIMO
```

### El factor MÁS IMPORTANTE: el paralelismo de consumo

```
REGLA DE ORO: el número de particiones marca el LÍMITE de paralelismo de consumo.

Topic con 6 particiones:
- 1 consumer en el grupo   → ese consumer procesa las 6 particiones (secuencial entre ellas)
- 3 consumers en el grupo  → cada uno procesa 2 particiones
- 6 consumers en el grupo  → cada uno procesa 1 partición (paralelismo MÁXIMO)
- 8 consumers en el grupo  → 6 trabajan, 2 se quedan SIN PARTICIÓN (ociosos) ❌

┌─────────────────────────────────────────────────────┐
│  Consumer Group: payment-processor (6 particiones)   │
├─────────────────────────────────────────────────────┤
│  Pod 1 → Partición 0, 1                              │
│  Pod 2 → Partición 2, 3                              │
│  Pod 3 → Partición 4, 5                              │
│  Pod 4 → (sin partición asignada, IDLE) ❌            │
└─────────────────────────────────────────────────────┘
```

> **Consecuencia práctica:** si sabes que vas a escalar a 10 pods en Black Friday,
> necesitas AL MENOS 10 particiones desde el principio, o esos pods extra no sirven de nada.

### Trade-offs de tener MUCHAS particiones (no siempre "más es mejor")

```
✅ Ventajas de más particiones:
  - Más paralelismo de consumo posible
  - Mejor distribución de carga

❌ Desventajas de más particiones:
  - Más overhead en el broker (cada partición = ficheros abiertos, memoria)
  - Rebalances más lentos (más particiones que reasignar)
  - Más latencia en producer si usas acks=all (esperar a más réplicas)
  - Límite práctico: miles de particiones por broker empiezan a degradar el cluster
  - Si luego reduces particiones... NO SE PUEDE (ver sección 6)
```

### La recomendación práctica que das en la entrevista

> 💬 *"Empiezo calculando el throughput objetivo dividido entre el throughput que puede
> manejar un solo consumer con la lógica de negocio real (no en teoría). Además, dejo
> margen para escalado futuro — si preveo que en 2 años necesitaré 20 pods, empiezo con
> más particiones de las estrictamente necesarias hoy, porque aumentar particiones
> después tiene riesgos serios de reordenar datos. Nunca voy 'sobre seguro' con miles de
> particiones porque eso degrada el cluster — es un equilibrio, no 'cuantas más mejor'."*

---

## 6️⃣ ⚠️ Qué pasa si AUMENTAS las particiones de un topic EN PRODUCCIÓN (trampa mortal)

### El problema que casi nadie ve venir

```bash
# Topic bank.payments.v1 tenía 3 particiones, lo subes a 6
kafka-topics.sh --bootstrap-server localhost:9092 \
  --alter --topic bank.payments.v1 --partitions 6
```

**Esto es MUY PELIGROSO si dependes del orden por key.** Aquí está el porqué:

```
ANTES (3 particiones):
hash("account-123") % 3 = 1   → siempre iba a la Partición 1

DESPUÉS (6 particiones):
hash("account-123") % 6 = 4   → ¡ahora va a la Partición 4!

Consecuencia:
- Los mensajes VIEJOS de "account-123" siguen en la Partición 1
- Los mensajes NUEVOS de "account-123" van a la Partición 4
- Un consumer que lea la Partición 4 NO VE el historial de esa cuenta
  que está en la Partición 1
- SE ROMPE el orden garantizado por key para TODAS las keys existentes
```

### La respuesta correcta en la entrevista

> 💬 *"Nunca aumento particiones de un topic existente en producción si dependo del
> orden por key, porque cambia la función de hash de asignación y rompe la garantía de
> que la misma key siempre va a la misma partición. Los mensajes históricos quedan
> 'huérfanos' en las particiones viejas mientras los nuevos van a particiones distintas.
> La forma segura es: crear un topic NUEVO con el número de particiones correcto desde
> el principio (dimensionado para el futuro), migrar los consumers, y deprecar el
> antiguo. Por eso el dimensionado inicial de particiones es una decisión que me tomo
> muy en serio, no algo que 'ya ajustaré después'."*

**Nota:** SÍ es seguro aumentar particiones si NO dependes de orden por key (ej: topics sin key o donde el orden no importa).

---

## 7️⃣ Rebalancing — qué pasa cuando cambia el número de consumers

### Los 3 tipos de estrategia de asignación (Partition Assignment Strategy)

```yaml
spring:
  kafka:
    consumer:
      properties:
        partition.assignment.strategy: org.apache.kafka.clients.consumer.CooperativeStickyAssignor
```

```
1. RANGE (por defecto histórico)
   Asigna rangos contiguos de particiones por topic a cada consumer.
   Problema: con varios topics, un mismo consumer puede acabar con 
   desproporcionadamente más particiones.

2. ROUND ROBIN
   Reparte particiones de forma más equilibrada entre consumers,
   pero en cada rebalance, TODAS las particiones se reasignan
   (incluso las que no necesitaban moverse) → mucho movimiento innecesario.

3. STICKY / COOPERATIVE STICKY (recomendado desde Kafka 2.4+)
   Minimiza el movimiento: intenta mantener las particiones donde estaban
   y solo reasigna las estrictamente necesarias.
   "Cooperative" además evita el "stop-the-world" rebalance: 
   los consumers NO paran de procesar mientras se rebalancea, 
   solo las particiones que van a cambiar de dueño.
```

> 💬 **Para el entrevistador:** *"Uso `CooperativeStickyAssignor` porque minimiza las
> pausas de procesamiento durante un rebalance. Con la estrategia eager por defecto
> antigua, TODOS los consumers dejan de procesar durante el rebalance completo, aunque
> solo 1 partición cambie de dueño. Con cooperative sticky, solo se pausa lo estrictamente
> necesario — en un sistema de pagos esto reduce ventanas de latencia elevada."*

### Cuándo se dispara un rebalance

```
1. Un consumer se une al grupo (escalado, nuevo pod)
2. Un consumer se va del grupo (caída, escalado hacia abajo)
3. Un consumer no envía heartbeat a tiempo (session.timeout.ms excedido)
4. Un consumer tarda demasiado entre polls (max.poll.interval.ms excedido)
   → Kafka asume que murió y reasigna sus particiones
   → ESTE es el caso del "doble procesamiento" que ya vimos en 03_KAFKA_MENSAJERIA.md
```

---

## 8️⃣ Producer: acks y su relación con particiones/réplicas

```yaml
# Esto ya está relacionado con particiones porque cada partición
# tiene réplicas en distintos brokers (factor de replicación)

acks=0     → no espera confirmación de NADIE (rápido, riesgo de pérdida total)
acks=1     → espera solo al LÍDER de la partición (broker que la posee)
acks=all   → espera a TODAS las réplicas in-sync (ISR) de esa partición
             (más lento, pero sin pérdida de datos si un broker cae)
```

```
Cada PARTICIÓN tiene:
- 1 LÍDER (broker que recibe todas las lecturas/escrituras de esa partición)
- N RÉPLICAS (copias en otros brokers, para tolerancia a fallos)

Partición 0:
  Líder    → Broker 1
  Réplica  → Broker 2
  Réplica  → Broker 3

Si Broker 1 cae, Kafka elige un nuevo líder entre las réplicas ISR
(In-Sync Replicas) automáticamente — esto es TRANSPARENTE para el producer/consumer
```

```yaml
# Configuración típica en banca (máxima seguridad)
replication.factor: 3       # cada partición tiene 3 copias
min.insync.replicas: 2      # al menos 2 deben confirmar para considerar el write exitoso
acks: all                   # el producer espera esa confirmación
```

> 💬 **Para el entrevistador:** *"En banca configuro `replication.factor=3` con
> `min.insync.replicas=2` y `acks=all`. Esto significa que puedo perder 1 broker sin
> perder datos ni disponibilidad de escritura — necesito al menos 2 de las 3 réplicas
> vivas para seguir aceptando escrituras. Es el equilibrio entre durabilidad y no
> bloquear el sistema por completo si un solo broker falla."*

---

## 9️⃣ Escenario integrador — Diseño completo de particionado para pagos

```
CONTEXTO: Sistema de pagos SEPA, pico de 5.000 TPS en Black Friday, 
necesito orden garantizado por cuenta, y escalar hasta 15 pods consumer.

DECISIONES:

1. Número de particiones: 20
   (margen sobre los 15 pods necesarios + throughput calculado)

2. Partition key: accountId
   (garantiza orden de eventos por cuenta: Created → Settled → Notified)

3. Replication factor: 3, min.insync.replicas: 2, acks: all
   (tolerancia a fallo de 1 broker sin perder datos)

4. Partition assignment strategy: CooperativeStickyAssignor
   (rebalances con mínima interrupción cuando escalo pods en Black Friday)

5. Monitorización: lag POR PARTICIÓN en Grafana, alerta si cualquier
   partición individual supera el 150% del lag promedio (detecta hot partitions)

6. Topic creado con las 20 particiones DESDE EL PRINCIPIO
   (nunca las aumentaré después, porque rompería el orden por accountId)
```

> Esta es la respuesta completa que un entrevistador senior en banca quiere escuchar
> cuando pregunta "diseña el particionado de un topic de pagos".

---

## 📌 Cheatsheet — Preguntas trampa de particionado

| Pregunta | Respuesta corta |
|---|---|
| ¿Kafka garantiza orden global en el topic? | No, solo orden DENTRO de cada partición |
| ¿Qué determina a qué partición va un mensaje? | `hash(key) % numParticiones` (o round-robin si key es null) |
| ¿Puedo tener más consumers que particiones? | Sí, pero los que sobran quedan IDLE (sin trabajo) |
| ¿Puedo tener menos consumers que particiones? | Sí, cada consumer procesa varias particiones |
| ¿Es seguro aumentar particiones en producción? | Solo si NO dependes de orden por key — si dependes, rompe la asignación hash |
| ¿Qué es una hot partition? | Una partición que recibe mucho más tráfico que las demás por mala elección de key |
| ¿Cómo se detecta una hot partition? | Mirando el LAG POR PARTICIÓN, no el lag total del consumer group |
| ¿Qué pasa si un consumer tarda mucho entre polls? | Kafka lo da por muerto (`max.poll.interval.ms`) y reasigna sus particiones → riesgo de doble procesamiento |
| ¿Cuál es la estrategia de rebalance recomendada hoy? | `CooperativeStickyAssignor` (menos disrupción) |

---

## 🗣️ Guion de cierre para el entrevistador

> *"El particionado es la decisión de diseño más importante en Kafka porque es difícil
> de cambiar después. Elijo la partition key basándome en qué conjunto de eventos
> necesitan orden entre sí — en banca, normalmente el accountId o customerId. Dimensiono
> el número de particiones pensando en el paralelismo de consumo que necesitaré a futuro,
> no solo hoy, porque aumentar particiones después rompe la asignación por key si dependo
> de orden. Monitorizo el lag por partición, no solo el total, para detectar hot
> partitions a tiempo. Y en producción uso `CooperativeStickyAssignor` para que los
> rebalances no paren todo el sistema de golpe."*

**Esta respuesta, sin que te la pregunten en partes, ya demuestra nivel senior.** 💪