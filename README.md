# 🚀 Microservicios con Apache Kafka - Guía Completa de Aprendizaje

## 📋 Índice

1. [¿Qué son los Microservicios?](#1---qué-son-los-microservicios)
2. [¿Qué es Apache Kafka?](#2---qué-es-apache-kafka)
3. [Arquitectura de este Proyecto](#3---arquitectura-de-este-proyecto)
4. [Cómo Ejecutar el Proyecto](#4---cómo-ejecutar-el-proyecto)
5. [Probar la Aplicación (Paso a Paso)](#5---probar-la-aplicación-paso-a-paso)
6. [Conceptos Clave Explicados](#6---conceptos-clave-explicados)
7. [Estructura del Código](#7---estructura-del-código)
8. [Flujo Completo de un Pedido](#8---flujo-completo-de-un-pedido)
9. [Glosario de Términos](#9---glosario-de-términos)
10. [Siguientes Pasos para Aprender](#10---siguientes-pasos-para-aprender)

---

## 1 - ¿Qué son los Microservicios?

### Monolito vs Microservicios

**Monolito** = Una sola aplicación que hace todo:

```
┌─────────────────────────────────┐
│         MI APLICACIÓN           │
│  ┌──────┬──────────┬─────────┐  │
│  │Pedidos│Inventario│Notific. │  │
│  └──────┴──────────┴─────────┘  │
│         Base de Datos           │
└─────────────────────────────────┘
```

**Microservicios** = Varias aplicaciones pequeñas e independientes:

```
┌──────────┐    ┌───────────────┐    ┌────────────────┐
│  Pedidos │    │  Inventario   │    │ Notificaciones │
│ (Puerto  │    │   (Puerto     │    │    (Puerto     │
│  8081)   │    │    8082)      │    │     8083)      │
└──────────┘    └───────────────┘    └────────────────┘
     │                 │                      │
     └────────────── KAFKA ──────────────────┘
```

### Ventajas de los Microservicios

| Ventaja | Explicación |
|---------|-------------|
| **Independencia** | Puedes actualizar un servicio sin tocar los demás |
| **Escalabilidad** | Si "Pedidos" tiene mucha carga, escalas solo ese servicio |
| **Tecnología mixta** | Cada servicio puede usar diferente lenguaje/BD |
| **Equipos autónomos** | Cada equipo es dueño de su microservicio |
| **Resiliencia** | Si un servicio cae, los demás siguen funcionando |

### Desventajas

| Desventaja | Explicación |
|------------|-------------|
| **Complejidad** | Más servicios = más cosas que configurar y monitorizar |
| **Red** | La comunicación por red es más lenta que llamadas en memoria |
| **Consistencia** | Mantener datos coherentes entre servicios es difícil |
| **Debugging** | Rastrear un error a través de varios servicios es complejo |

---

## 2 - ¿Qué es Apache Kafka?

### Explicación Simple

Kafka es un **sistema de mensajería** (message broker). Piensa en él como un **buzón de correo central** donde los servicios dejan y recogen mensajes.

```
                    ┌─────────────────────┐
  PRODUCTOR ──────► │    APACHE KAFKA     │ ──────► CONSUMIDOR
  (envía mensaje)   │                     │         (lee mensaje)
                    │  Topic: order-events│
                    │  ┌─┬─┬─┬─┬─┬─┬─┬─┐ │
                    │  │1│2│3│4│5│6│7│8│ │ ← mensajes ordenados
                    │  └─┴─┴─┴─┴─┴─┴─┴─┘ │
                    └─────────────────────┘
```

### Conceptos Fundamentales de Kafka

#### 📌 Topic

Un **canal de mensajes** con un nombre. Como un "buzón" con etiqueta.

- `order-events` → Aquí van los eventos de pedidos
- `inventory-events` → Aquí van los resultados de inventario

#### 📌 Producer (Productor)

Quien **envía** mensajes a un topic.

```java
// Ejemplo: enviar un mensaje al topic "order-events"
kafkaTemplate.send("order-events", orderId, jsonMessage);
```

#### 📌 Consumer (Consumidor)

Quien **lee** mensajes de un topic.

```java
// Ejemplo: escuchar mensajes del topic "order-events"
@KafkaListener(topics = "order-events", groupId = "inventory-group")
public void handleEvent(String message) {
    // procesar el mensaje
}
```

#### 📌 Consumer Group (Grupo de Consumidores)

Un identificador que agrupa consumidores. **Cada grupo recibe TODOS los mensajes**.

```
Topic: order-events
  │
  ├──► Consumer Group "inventory-group"  → inventory-service (recibe TODOS)
  │
  └──► Consumer Group "notification-group" → notification-service (recibe TODOS)
```

Si tienes 3 instancias de inventory-service con el mismo groupId, Kafka reparte los mensajes entre las 3 (cada mensaje se procesa UNA sola vez).

#### 📌 Partition (Partición)

Subdivisión de un topic para permitir procesamiento en paralelo.

```
Topic: order-events
  ├── Partition 0: [msg1, msg4, msg7]
  ├── Partition 1: [msg2, msg5, msg8]
  └── Partition 2: [msg3, msg6, msg9]
```

#### 📌 Offset

Posición de un mensaje dentro de una partición. Kafka recuerda qué offset ha leído cada Consumer Group.

---

## 3 - Arquitectura de este Proyecto

### Diagrama de Arquitectura

```
                         ┌──────────────────────────────────────────┐
                         │              APACHE KAFKA                │
                         │                                          │
  ┌───────────────┐      │  ┌──────────────┐  ┌─────────────────┐  │     ┌──────────────────┐
  │               │ ───► │  │ order-events  │  │inventory-events │  │ ──► │                  │
  │ ORDER SERVICE │      │  │              │  │                 │  │     │  NOTIFICATION    │
  │  (Port 8081)  │ ◄─── │  │  Pedidos     │  │  Resultados    │  │ ──► │  SERVICE         │
  │               │      │  │  creados     │  │  de stock      │  │     │  (Port 8083)     │
  └───────────────┘      │  └──────────────┘  └─────────────────┘  │     └──────────────────┘
        │                │         │                  ▲             │
        │                │         ▼                  │             │
        │                │  ┌──────────────────────────────┐       │
        │                │  │      INVENTORY SERVICE        │       │
        │                │  │        (Port 8082)            │       │
        │                │  └──────────────────────────────┘       │
        │                └──────────────────────────────────────────┘
  ┌─────▼──────┐
  │  Cliente   │
  │  (curl /   │
  │  Postman)  │
  └────────────┘
```

### Los 3 Microservicios

| Servicio | Puerto | Rol | Produce | Consume |
|----------|--------|-----|---------|---------|
| **order-service** | 8081 | Gestión de pedidos | `order-events` | `inventory-events` |
| **inventory-service** | 8082 | Gestión de inventario | `inventory-events` | `order-events` |
| **notification-service** | 8083 | Envío de notificaciones | — | `order-events`, `inventory-events` |

### Los 2 Topics de Kafka

| Topic | Quién publica | Quién consume | Contenido |
|-------|---------------|---------------|-----------|
| `order-events` | order-service | inventory-service, notification-service | Pedidos nuevos |
| `inventory-events` | inventory-service | order-service, notification-service | Resultado del stock |

---

## 4 - Cómo Ejecutar el Proyecto

### Requisitos Previos

- **Java 17+** instalado
- **Maven** instalado (o usa el wrapper `./mvnw`)
- **Docker** instalado (para Kafka)

### Paso 1: Arrancar Kafka con Docker

```bash
# Desde la raíz del proyecto
docker-compose up -d

# Verificar que Kafka está corriendo
docker ps
# Deberías ver el contenedor "kafka-broker"
```

### Paso 2: Compilar el Proyecto

```bash
# Desde la raíz del proyecto
mvnw.cmd clean package -DskipTests
```

### Paso 3: Arrancar los 3 Microservicios

Abre **3 terminales diferentes** y ejecuta uno en cada una:

**Terminal 1 - Order Service:**

```bash
cd order-service
..\mvnw.cmd spring-boot:run
```

**Terminal 2 - Inventory Service:**

```bash
cd inventory-service
..\mvnw.cmd spring-boot:run
```

**Terminal 3 - Notification Service:**

```bash
cd notification-service
..\mvnw.cmd spring-boot:run
```

### Verificar que todo está corriendo

- <http://localhost:8081/api/orders> → `[]` (lista vacía)
- <http://localhost:8082/api/inventory> → Lista de productos con stock
- <http://localhost:8083/api/notifications> → `[]` (lista vacía)

---

## 5 - Probar la Aplicación (Paso a Paso)

### 🧪 Test 1: Crear un pedido exitoso (hay stock)

```bash
curl -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\": \"LAPTOP-001\", \"quantity\": 2, \"customerEmail\": \"juan@email.com\"}"
```

**Qué sucede internamente:**

1. ✅ `order-service` crea el pedido con status `PENDING`
2. ✅ `order-service` publica `OrderCreatedEvent` en topic `order-events`
3. ✅ `inventory-service` recibe el evento, verifica stock (10 laptops), reserva 2
4. ✅ `inventory-service` publica `InventoryEvent(RESERVED)` en `inventory-events`
5. ✅ `order-service` recibe el evento y cambia status a `CONFIRMED`
6. ✅ `notification-service` recibe AMBOS eventos y "envía" 2 emails

**Verificar resultados:**

```bash
# Ver el pedido (debería estar CONFIRMED)
curl http://localhost:8081/api/orders

# Ver el inventario (LAPTOP-001 debería tener 8 unidades ahora)
curl http://localhost:8082/api/inventory/LAPTOP-001

# Ver las notificaciones (deberían haber 2)
curl http://localhost:8083/api/notifications
```

### 🧪 Test 2: Crear un pedido que falle (sin stock suficiente)

```bash
curl -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\": \"LAPTOP-001\", \"quantity\": 999, \"customerEmail\": \"maria@email.com\"}"
```

**Qué sucede:**

1. ✅ `order-service` crea el pedido con status `PENDING`
2. ✅ `inventory-service` recibe el evento, NO hay 999 laptops → rechaza
3. ✅ `order-service` recibe el rechazo y cambia status a `REJECTED`
4. ✅ `notification-service` envía email de cancelación

### 🧪 Test 3: Producto que no existe

```bash
curl -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\": \"NO-EXISTE\", \"quantity\": 1, \"customerEmail\": \"test@email.com\"}"
```

### 📋 Productos disponibles para probar

| productId | Nombre | Stock Inicial |
|-----------|--------|:-------------:|
| `LAPTOP-001` | Laptop Gaming Pro | 10 |
| `PHONE-001` | Smartphone Ultra | 25 |
| `TABLET-001` | Tablet Air | 15 |
| `HEADSET-001` | Auriculares Wireless | 50 |
| `MOUSE-001` | Mouse Ergonómico | 100 |

---

## 6 - Conceptos Clave Explicados

### 🔄 Event-Driven Architecture (Arquitectura dirigida por eventos)

En vez de que los servicios se llamen directamente entre sí (acoplamiento), **publican eventos** y los servicios interesados los **escuchan**.

```
❌ ACOPLADO (REST directo):
   order-service ──HTTP──► inventory-service ──HTTP──► notification-service

✅ DESACOPLADO (Eventos con Kafka):
   order-service ──► Kafka ──► inventory-service
                          └──► notification-service
```

**Ventajas del desacoplamiento:**

- Si `notification-service` se cae, los pedidos siguen funcionándose
- Puedes añadir nuevos servicios sin modificar los existentes
- Cada servicio procesa a su propio ritmo

### 📦 Serialización JSON

Los mensajes de Kafka son **bytes**. Necesitamos convertir objetos Java ↔ JSON ↔ bytes.

```
Objeto Java → ObjectMapper.writeValueAsString() → JSON String → Kafka (bytes)
Kafka (bytes) → JSON String → ObjectMapper.readValue() → Objeto Java
```

```java
// PRODUCIR: Java → JSON → Kafka
String json = objectMapper.writeValueAsString(event); // {"orderId":"123","productId":"LAPTOP-001",...}
kafkaTemplate.send("order-events", orderId, json);

// CONSUMIR: Kafka → JSON → Java
OrderCreatedEvent event = objectMapper.readValue(jsonMessage, OrderCreatedEvent.class);
```

### 🔑 Message Key (Clave del mensaje)

Al enviar un mensaje a Kafka, puedes incluir una **clave**:

```java
kafkaTemplate.send(topic, KEY, value);
```

La clave determina a qué **partición** va el mensaje. Mensajes con la misma clave van siempre a la misma partición, lo que garantiza **orden de procesamiento**.

En nuestro caso usamos el `orderId` como clave → todos los eventos de un mismo pedido se procesan en orden.

### 🏗️ Patrón SAGA (Simplificado)

Nuestro proyecto implementa un **patrón SAGA coreografiado** simplificado:

```
1. order-service: Crear pedido (PENDING) → Publicar evento
2. inventory-service: Reservar stock → Publicar resultado
3. order-service: Actualizar pedido (CONFIRMED/REJECTED)
```

En un sistema real, si el paso 2 falla después de haber reservado stock, necesitarías una **compensación** (devolver el stock).

### 🗄️ Base de Datos por Servicio

Cada microservicio tiene su **propia base de datos** (o en nuestro caso, su propio `ConcurrentHashMap`). NUNCA comparten base de datos.

```
order-service      → Su propio HashMap de pedidos
inventory-service  → Su propio HashMap de inventario
notification-service → Su propio HashMap de notificaciones
```

Esto garantiza **independencia total** entre servicios.

---

## 7 - Estructura del Código

```
demo/
├── pom.xml                          ← POM padre (agregador Maven)
├── docker-compose.yml               ← Kafka con Docker
├── README.md                        ← Esta documentación
│
├── order-service/                   ← MICROSERVICIO 1: Pedidos
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/orderservice/
│       │   ├── OrderServiceApplication.java   ← Punto de entrada
│       │   ├── config/
│       │   │   └── KafkaConfig.java           ← Creación de topics
│       │   ├── controller/
│       │   │   └── OrderController.java       ← API REST
│       │   ├── model/
│       │   │   ├── Order.java                 ← Entidad pedido
│       │   │   └── OrderStatus.java           ← Enum de estados
│       │   ├── event/
│       │   │   ├── OrderCreatedEvent.java     ← DTO evento enviado
│       │   │   └── InventoryEvent.java        ← DTO evento recibido
│       │   ├── kafka/
│       │   │   ├── OrderEventProducer.java    ← PRODUCTOR Kafka
│       │   │   └── InventoryEventListener.java← CONSUMIDOR Kafka
│       │   └── repository/
│       │       └── OrderRepository.java       ← "BD" simulada
│       └── resources/
│           └── application.properties         ← Configuración
│
├── inventory-service/               ← MICROSERVICIO 2: Inventario
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/inventoryservice/
│       │   ├── InventoryServiceApplication.java
│       │   ├── config/KafkaConfig.java
│       │   ├── controller/InventoryController.java
│       │   ├── model/InventoryItem.java
│       │   ├── event/
│       │   │   ├── OrderCreatedEvent.java
│       │   │   └── InventoryEvent.java
│       │   ├── kafka/
│       │   │   ├── OrderEventListener.java     ← CONSUME pedidos
│       │   │   └── InventoryEventProducer.java ← PRODUCE resultados
│       │   └── repository/
│       │       └── InventoryRepository.java    ← "BD" con datos iniciales
│       └── resources/
│           └── application.properties
│
└── notification-service/            ← MICROSERVICIO 3: Notificaciones
    ├── pom.xml
    └── src/main/
        ├── java/com/example/notificationservice/
        │   ├── NotificationServiceApplication.java
        │   ├── config/KafkaConfig.java
        │   ├── controller/NotificationController.java
        │   ├── model/Notification.java
        │   ├── event/
        │   │   ├── OrderCreatedEvent.java
        │   │   └── InventoryEvent.java
        │   ├── kafka/
        │   │   ├── OrderEventListener.java       ← CONSUME de order-events
        │   │   └── InventoryEventListener.java   ← CONSUME de inventory-events
        │   └── repository/
        │       └── NotificationRepository.java
        └── resources/
            └── application.properties
```

### Capas de cada Microservicio

```
┌─────────────────────────────────────────────┐
│  Controller   → Recibe peticiones HTTP       │
│       ↓                                      │
│  Service/     → Lógica de negocio            │
│  Producer                                    │
│       ↓                                      │
│  Repository   → Acceso a datos (simulado)    │
│                                              │
│  Listener     → Recibe eventos de Kafka      │
│       ↓                                      │
│  Repository   → Actualiza datos              │
└─────────────────────────────────────────────┘
```

---

## 8 - Flujo Completo de un Pedido

```
 CLIENTE                ORDER-SERVICE         KAFKA              INVENTORY-SERVICE      NOTIFICATION-SERVICE
    │                        │                  │                       │                        │
    │  POST /api/orders      │                  │                       │                        │
    │──────────────────────► │                  │                       │                        │
    │                        │                  │                       │                        │
    │                        │  Guardar pedido  │                       │                        │
    │                        │  (PENDING)       │                       │                        │
    │                        │                  │                       │                        │
    │   201 Created          │  Publicar        │                       │                        │
    │◄────────────────────── │  OrderCreated    │                       │                        │
    │                        │────────────────► │                       │                        │
    │                        │                  │  Leer order-events    │                        │
    │                        │                  │ ─────────────────────►│                        │
    │                        │                  │                       │                        │
    │                        │                  │  Leer order-events    │                        │
    │                        │                  │ ──────────────────────│───────────────────────►│
    │                        │                  │                       │                        │
    │                        │                  │                       │  Verificar stock       │
    │                        │                  │                       │  Reservar stock        │
    │                        │                  │                       │                        │
    │                        │                  │  InventoryEvent       │  📧 Email: "Pedido    │
    │                        │                  │◄─────────────────────│     recibido"          │
    │                        │                  │                       │                        │
    │                        │  Leer inv-events │                       │                        │
    │                        │◄────────────────│                       │                        │
    │                        │                  │  Leer inv-events      │                        │
    │                        │  Actualizar      │ ──────────────────────│───────────────────────►│
    │                        │  pedido          │                       │                        │
    │                        │  (CONFIRMED)     │                       │  📧 Email: "Pedido    │
    │                        │                  │                       │     confirmado"        │
```

---

## 9 - Glosario de Términos

| Término | Definición |
|---------|------------|
| **Microservicio** | Aplicación pequeña e independiente con una responsabilidad específica |
| **Broker** | Servidor de Kafka que almacena y distribuye mensajes |
| **Topic** | Canal con nombre donde se publican mensajes en Kafka |
| **Producer** | Componente que envía mensajes a un topic |
| **Consumer** | Componente que lee mensajes de un topic |
| **Consumer Group** | Grupo lógico de consumidores. Cada grupo recibe todos los mensajes |
| **Partition** | Subdivisión de un topic para paralelismo |
| **Offset** | Posición de un mensaje dentro de una partición |
| **Event** | Mensaje que describe algo que ocurrió (ej: "pedido creado") |
| **DTO** | Data Transfer Object - Objeto para transferir datos entre servicios |
| **SAGA** | Patrón para manejar transacciones distribuidas entre microservicios |
| **KRaft** | Modo de Kafka sin Zookeeper (más simple, recomendado desde Kafka 3.3+) |
| **Serialización** | Convertir un objeto a formato transmisible (ej: Java → JSON) |
| **Deserialización** | Convertir datos recibidos a un objeto (ej: JSON → Java) |
| **@KafkaListener** | Anotación de Spring que marca un método como consumidor de Kafka |
| **KafkaTemplate** | Clase de Spring para enviar mensajes a Kafka |

---

## 10 - Siguientes Pasos para Aprender

### Nivel Intermedio

1. **Añadir base de datos real** → Reemplazar `ConcurrentHashMap` por PostgreSQL con Spring Data JPA
2. **Spring Cloud Gateway** → Añadir un API Gateway como punto de entrada único
3. **Service Discovery** → Usar Eureka o Consul para que los servicios se encuentren entre sí
4. **Docker** → Containerizar cada microservicio con Dockerfile
5. **Error Handling** → Implementar Dead Letter Queue (DLQ) para mensajes fallidos

### Nivel Avanzado

6. **Circuit Breaker** → Usar Resilience4j para manejar fallos de comunicación
2. **Distributed Tracing** → Usar Zipkin/Jaeger para rastrear peticiones entre servicios
3. **CQRS** → Separar lectura y escritura en diferentes modelos
4. **Event Sourcing** → Almacenar todos los eventos como fuente de verdad
5. **Kubernetes** → Desplegar los microservicios en un cluster de K8s

### Recursos Recomendados

- 📖 [Spring for Apache Kafka - Documentación Oficial](https://docs.spring.io/spring-kafka/reference/)
- 📖 [Kafka: The Definitive Guide (Confluent)](https://www.confluent.io/resources/kafka-the-definitive-guide-v2/)
- 📖 [Microservices Patterns - Chris Richardson](https://microservices.io/patterns/index.html)
- 🎥 [Spring Boot Microservices - Amigoscode (YouTube)](https://www.youtube.com/results?search_query=spring+boot+microservices+kafka)

---

## ⚠️ Notas Importantes

1. **Las "bases de datos" son simuladas** → Usan `ConcurrentHashMap` en memoria. Los datos se pierden al reiniciar.
2. **Los eventos están duplicados** → Cada servicio tiene su propia copia de `OrderCreatedEvent` e `InventoryEvent`. Esto es intencional en microservicios (independencia).
3. **No hay seguridad** → En producción necesitarías autenticación (JWT), HTTPS, y ACLs en Kafka.
4. **Un solo broker** → En producción usarías un cluster de 3+ brokers para alta disponibilidad.

---

*Creado como proyecto de aprendizaje de Microservicios con Apache Kafka y Spring Boot*
