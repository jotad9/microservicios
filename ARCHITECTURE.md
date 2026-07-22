# Arquitectura Hexagonal + DDD + TDD (explicado para principiantes)

Este documento explica como esta construido el proyecto por dentro.

Objetivo:

- Entender la arquitectura sin asumir experiencia previa.
- Saber donde leer codigo segun lo que quieras aprender.
- Conectar teoria (hexagonal) con este repo real.

## 1) Idea principal de Arquitectura Hexagonal

La regla mas importante es:

**el negocio no depende de tecnologia**.

Eso significa:

- El dominio no debe saber de Spring, Kafka ni base de datos.
- El dominio solo conoce reglas del negocio y contratos (interfaces).
- Los detalles tecnicos se conectan desde afuera.

## 2) Capas del proyecto

Cada microservicio sigue esta estructura:

```text
{service}/src/main/java/com/example/{service}/
  domain/
    model/
    port/input/
    port/output/
    exception/
  application/service/
  infrastructure/
    adapter/input/rest/
    adapter/input/messaging/
    adapter/output/persistence/
    adapter/output/messaging/
    config/
```

### Que significa cada capa

1. `domain`
   - Corazon del negocio.
   - Entidades y reglas.
   - No usa framework.

2. `application`
   - Casos de uso.
   - Orquesta el dominio.
   - Usa puertos para hablar con el exterior.

3. `infrastructure`
   - Implementa detalles tecnicos.
   - REST controllers, Kafka listeners/producers, repositorios.

## 3) Que son puertos y adaptadores

### Puertos (Ports)

Son interfaces.

- `port/input`: lo que el sistema permite hacer (casos de uso).
- `port/output`: lo que el sistema necesita de afuera (persistir, publicar eventos, enviar email).

### Adaptadores (Adapters)

Son implementaciones concretas de esos puertos.

- Input adapter REST: convierte HTTP a caso de uso.
- Input adapter Kafka: convierte mensaje Kafka a caso de uso.
- Output adapter persistence: guarda datos.
- Output adapter messaging: publica eventos en Kafka.

## 4) Ejemplo completo en este proyecto

Escenario: crear pedido.

1. Llega `POST /api/orders` a `order-service`.
2. Controller (adapter input REST) llama a un use case (`port/input`).
3. Servicio de aplicacion valida y crea entidad de dominio.
4. Usa un puerto de salida para guardar pedido.
5. Usa otro puerto de salida para publicar evento en `order-events`.
6. `inventory-service` consume, procesa stock y publica `inventory-events`.
7. `order-service` consume resultado y cambia estado del pedido.

## 5) DDD aplicado aqui

Puntos visibles en el codigo:

- Entidades con comportamiento (no solo datos).
- Excepciones de dominio.
- Casos de uso claros por responsabilidad.
- Lenguaje ubicuo: nombres del dominio (order, inventory, reservation).

## 6) TDD en este repositorio

Tipos de test:

- Dominio: validan reglas puras.
- Aplicacion: validan orquestacion con mocks.
- Integracion (Kafka): validan flujos reales de mensajes, por ejemplo DLQ.

## 7) DLQ dentro de la arquitectura

La DLQ pertenece a infraestructura de mensajeria.

Flujo:

1. Listener recibe mensaje.
2. Si falla deserializacion/procesamiento, `DefaultErrorHandler` reintenta.
3. Si falla de nuevo, `DeadLetterPublishingRecoverer` envia a `*.dlq`.

Esto protege al sistema:

- No se pierde el mensaje.
- No se bloquea el consumo principal.
- Puedes inspeccionar y reprocesar despues.

## 8) Mapa de responsabilidades por microservicio

| Servicio | Responsabilidad principal |
|---|---|
| `order-service` | Crear pedidos y actualizar estado segun inventario |
| `inventory-service` | Validar/reservar stock |
| `notification-service` | Notificar eventos de pedido e inventario |

## 9) Vista de despliegue en Kubernetes

En Kubernetes cada componente vive en un `Pod` y se expone internamente con un `Service`.

```text
Cliente -> order-service (svc:8081)
                    \-> publica order-events -> Kafka (svc:9092)

Kafka -> inventory-service (consume order-events)
Kafka -> notification-service (consume order-events e inventory-events)

inventory-service -> publica inventory-events -> Kafka
order-service -> consume inventory-events y actualiza estado del pedido
```

Recursos Kubernetes incluidos en este repo:

- `k8s/base/namespace.yaml`
- `k8s/base/kafka.yaml`
- `k8s/base/order-service.yaml`
- `k8s/base/inventory-service.yaml`
- `k8s/base/notification-service.yaml`
- `k8s/overlays/local/kustomization.yaml`

Decisiones de arquitectura para local:

- Kafka en `single broker` para bajar complejidad.
- `emptyDir` para datos Kafka (entorno de laboratorio, no productivo).
- Exposicion por `kubectl port-forward` para no depender de NodePort especifico.

## 10) Como leer el codigo sin perderte

Orden recomendado para empezar:

1. Endpoint REST de entrada (`adapter/input/rest`).
2. Caso de uso (`domain/port/input` + `application/service`).
3. Entidad de dominio (`domain/model`).
4. Publicacion o consumo Kafka (`adapter/output/messaging` o `adapter/input/messaging`).
5. Config Kafka (`infrastructure/config/KafkaConfig`).

## 11) Checklist de calidad arquitectonica

Cuando agregues funcionalidad nueva, valida esto:

- [ ] La regla de negocio vive en `domain`, no en controller.
- [ ] El caso de uso se define como puerto de entrada.
- [ ] El acceso externo va por puertos de salida.
- [ ] Infraestructura solo implementa interfaces del dominio.
- [ ] Hay tests del caso de uso y, si aplica, de integracion.

## 12) Ejecucion rapida para levantar Kafka y servicios

Ruta A - Docker Compose (solo Kafka) + servicios fuera de Kubernetes:

```bat
docker compose up -d
mvnw.cmd clean test
```

Luego levantar cada modulo en una terminal:

```bat
cd C:\Users\joter\IdeaProjects\demo\order-service
..\mvnw.cmd spring-boot:run
```

```bat
cd C:\Users\joter\IdeaProjects\demo\inventory-service
..\mvnw.cmd spring-boot:run
```

```bat
cd C:\Users\joter\IdeaProjects\demo\notification-service
..\mvnw.cmd spring-boot:run
```

Ruta B - Kubernetes local completo:

```bat
cd C:\Users\joter\IdeaProjects\demo
docker build -f order-service\Dockerfile -t demo/order-service:local .
docker build -f inventory-service\Dockerfile -t demo/inventory-service:local .
docker build -f notification-service\Dockerfile -t demo/notification-service:local .
kubectl apply -k k8s/overlays/local
```

## 13) Flujo detallado de createOrder — los 2 caminos que se abren

Cuando llega un `POST /api/orders`, el sistema abre **2 flujos independientes** después del servicio de aplicación.

### 🔵 Flujo 1 — Persistencia en Base de Datos

```text
HTTP POST /orders
      │
      ▼
OrderController  (Adaptador driving - REST)
      │  llama al puerto de entrada
      ▼
CreateOrderUseCase  (interfaz / puerto de entrada)
      │  implementado por
      ▼
OrderApplicationService.createOrder()
      │
      │  orderRepository.save(order)
      ▼
OrderRepositoryPort  (interfaz - puerto de salida)
      │  implementado por
      ▼
OrderRepositoryAdapter  (Adaptador driven - JPA / InMemory)
      │  convierte Order → OrderEntity (si es JPA)
      ▼
JpaRepository / Spring Data
      │
      ▼
💾 BASE DE DATOS (H2 / PostgreSQL)
```

### 🟠 Flujo 2 — Publicación de Evento en Kafka

```text
OrderApplicationService.createOrder()
      │
      │  orderEventPublisher.publishOrderCreated(order)
      ▼
OrderEventPublisherPort  (interfaz - puerto de salida)
      │  implementado por
      ▼
KafkaOrderEventPublisher  (Adaptador driven - Kafka)
      │  serializa Order → OrderCreatedEvent (JSON)
      ▼
KafkaTemplate.send("order-events", event)
      │
      ▼
📨 KAFKA (topic: order-events)
      │
      ├──▶ inventory-service  (consume el evento → reserva stock)
      │
      └──▶ notification-service  (consume el evento → envía email)
```

> **Los 2 flujos son independientes:** si Kafka falla, la BD ya guardó el pedido.
> Si la BD falla, nunca llega a publicar en Kafka.

---

### 🗺️ Vista general del sistema completo

```text
                    ┌─────────────────────────────────┐
                    │         ORDER-SERVICE            │
                    │                                  │
[Cliente] ─HTTP──▶ │  Controller                      │
                    │      │                           │
                    │      ▼                           │
                    │  CreateOrderUseCase (puerto)     │
                    │      │                           │
                    │      ▼                           │
                    │  OrderApplicationService         │
                    │      │                           │
                    │   ┌──┴──────────────────┐        │
                    │   │                     │        │
                    │   ▼                     ▼        │
                    │ RepositoryPort    EventPublisherPort│
                    │  (interfaz)         (interfaz)   │
                    │   │                     │        │
                    └───┼─────────────────────┼────────┘
                        │                     │
                        ▼                     ▼
                    💾 Base de          📨 Kafka
                     Datos               Topic
                                          │
                              ┌───────────┴───────────┐
                              ▼                       ▼
                    inventory-service      notification-service
                    (reserva stock)        (envía email)
```

---

## 14) Repositorio InMemory vs JPA — cómo funciona el save()

`Order` es una **entidad de dominio pura**, sin ninguna anotación JPA (`@Entity`, `@Table`, etc.).
El `save()` no va directo a una BD, va primero a un **puerto** (interfaz), y el adaptador decide cómo guardar.

### Ahora mismo — InMemory (desarrollo/tests)

```java
// Solo guarda el objeto Order en un HashMap en RAM
public Order save(Order order) {
    orders.put(order.getId(), order);  // desaparece al reiniciar la app
    return order;
}
```

### Con Base de Datos real — flujo JPA

```text
OrderApplicationService
        │
        │  orderRepository.save(order)  ← habla con la interfaz
        ▼
OrderRepositoryPort (interfaz)
        │  Spring inyecta el adaptador JPA automáticamente
        ▼
JpaOrderRepositoryAdapter
        │
        ├─ 1. Order (dominio) ──▶ OrderEntity (JPA)   [mapper]
        │
        ├─ 2. jpaRepo.save(entity) ──▶ Spring genera:
        │      INSERT INTO orders (id, product_id, quantity...) VALUES (...)
        │
        └─ 3. devuelve Order (dominio) limpio
```

Para cambiar de InMemory a JPA **no se toca ni una línea del dominio ni de la aplicación**.
Solo se intercambia el adaptador activo:

```text
              OrderRepositoryPort (interfaz)
                       │
          ┌────────────┴────────────┐
          ▼                         ▼
InMemoryOrderRepository      JpaOrderRepositoryAdapter
(desarrollo / tests)          (producción con BD real)
```

---

## 15) ReservationResult — el objeto que viaja entre servicios

Cuando `inventory-service` termina de procesar la reserva, construye un **Value Object** con el resultado:

```java
ReservationResult result = ReservationResult.success(
    orderId,    // "order-123"
    productId,  // "product-ABC"
    "Stock reservado: 3 unidades de Laptop Gamer"
);
```

Usa un **Factory Method estático** para que el código sea legible:

| Sin Factory Method | Con Factory Method |
|---|---|
| `new ReservationResult(id, pid, true, msg)` | `ReservationResult.success(id, pid, msg)` |
| Hay que saber que `true` = éxito | El nombre lo dice solo |
| Fácil equivocarse con el booleano | Intuitivo y limpio |

El objeto viaja así:

```text
ReservationResult.success(...)
        │
        ▼
inventoryEventPublisher.publishInventoryResult(result)
        │
        ▼
Kafka publica en inventory-events
        │
        ▼
order-service / notification-service reciben:
"✅ el stock SÍ fue reservado para este pedido"
```

---

## 16) Resumen final

Si recuerdas solo una cosa, que sea esta:

**la arquitectura hexagonal separa el negocio de la tecnologia para que el sistema sea mas mantenible, testeable y evolutivo.**

