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

## 9) Como leer el codigo sin perderte

Orden recomendado para empezar:

1. Endpoint REST de entrada (`adapter/input/rest`).
2. Caso de uso (`domain/port/input` + `application/service`).
3. Entidad de dominio (`domain/model`).
4. Publicacion o consumo Kafka (`adapter/output/messaging` o `adapter/input/messaging`).
5. Config Kafka (`infrastructure/config/KafkaConfig`).

## 10) Checklist de calidad arquitectonica

Cuando agregues funcionalidad nueva, valida esto:

- [ ] La regla de negocio vive en `domain`, no en controller.
- [ ] El caso de uso se define como puerto de entrada.
- [ ] El acceso externo va por puertos de salida.
- [ ] Infraestructura solo implementa interfaces del dominio.
- [ ] Hay tests del caso de uso y, si aplica, de integracion.

## 11) Ejecucion rapida  para levantar kafka(referencia)

Desde `C:\Users\joter\IdeaProjects\demo`:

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

## 12) Resumen final

Si recuerdas solo una cosa, que sea esta:

**la arquitectura hexagonal separa el negocio de la tecnologia para que el sistema sea mas mantenible, testeable y evolutivo.**

