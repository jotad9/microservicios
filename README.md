# Microservicios con Kafka - Guia total para principiantes

Este proyecto esta pensado para aprender desde cero:

- Que es un microservicio.
- Como se comunican con Kafka.
- Como se aplica Arquitectura Hexagonal (Ports and Adapters).
- Como levantar todo en local en Windows.

Si nunca usaste microservicios, puedes seguir este README paso a paso.

## 1) Mapa rapido del proyecto

Hay 3 microservicios Java (Spring Boot) y 1 broker Kafka:

| Componente | Puerto | Que hace |
|---|---:|---|
| `order-service` | 8081 | Crea pedidos y publica eventos de pedido |
| `inventory-service` | 8082 | Reserva stock y publica resultado de stock |
| `notification-service` | 8083 | Escucha eventos y genera notificaciones |
| Kafka (`kafka-broker`) | 9092 | Transporta mensajes entre servicios |

Topics principales:

- `order-events`
- `inventory-events`

Topics DLQ (errores):

- `order-events.dlq`
- `inventory-events.dlq`

## 2) Concepto clave: de monolito a microservicios

En un monolito, todo vive en una sola aplicacion.

En este proyecto, cada responsabilidad esta separada en un proceso distinto:

- Pedidos en `order-service`
- Inventario en `inventory-service`
- Notificaciones en `notification-service`

Se hablan por eventos en Kafka, no por llamadas directas para todo.

Beneficio principal: menos acoplamiento.

## 3) Concepto clave: que es Kafka (explicado facil)

Kafka es un "correo" para eventos:

1. Un servicio publica un mensaje en un topic.
2. Otro servicio (o varios) lo consumen.
3. Cada consumer group lleva su propio avance (offset).

En este sistema:

- `order-service` publica en `order-events`.
- `inventory-service` y `notification-service` consumen `order-events`.
- `inventory-service` publica en `inventory-events`.
- `order-service` y `notification-service` consumen `inventory-events`.

## 3.1) Kafka en modo KRaft vs ZooKeeper (explicado facil)

Este proyecto usa Kafka en modo `KRaft`.

Que significa:

- Kafka se autogestiona.
- La metadata del cluster (topics, particiones, estado de brokers) la maneja Kafka.
- No hace falta levantar ZooKeeper aparte.

Diferencia rapida:

- `KRaft`: menos piezas, mas simple para local y para aprender.
- `Kafka + ZooKeeper`: arquitectura antigua con un servicio extra.

Por que aqui usamos KRaft y no ZooKeeper:

1. Menos complejidad operativa para principiantes.
2. Arranque mas simple en Docker (un solo servicio principal).
3. Enfoque alineado con la evolucion moderna de Kafka.

Cuando si tendria sentido ZooKeeper:

- Si trabajas con un entorno legacy ya montado asi.
- Si estas en una migracion gradual y aun no puedes cambiar todo.

## 4) Arquitectura Hexagonal sin tecnicismos raros

La idea: proteger el dominio de negocio.

- `domain`: reglas puras (sin Kafka, sin Spring, sin DB).
- `application`: orquesta casos de uso.
- `infrastructure`: detalles tecnicos (REST, Kafka, repositorios in-memory).

Traduccion practica:

- El dominio define **que necesita** (ports/interfaces).
- Infraestructura implementa **como se hace** (adapters).

Documento ampliado de arquitectura:

- `ARCHITECTURE.md`

## 5) Requisitos para ejecutar en local (Windows)

- Java 17 o superior
- Docker Desktop (si usaras Kafka con Docker)
- Maven Wrapper del proyecto (`mvnw.cmd`)

## 6) Levantar Kafka con Docker (opcion recomendada)

Desde `C:\Users\joter\IdeaProjects\demo`:

```bat
docker compose up -d
docker ps
```

Debes ver un contenedor llamado `kafka-broker`.

> Nota: tu repo usa `docker-compose.yml`, por eso `docker compose` funciona si Docker Desktop esta bien instalado y levantado.

## 7) Error que te aparecio y como resolverlo

Tu error:

`open //./pipe/dockerDesktopLinuxEngine: The system cannot find the file specified`

Significa que Docker Desktop no esta corriendo o el engine Linux no esta activo.

Pasos de solucion (en orden):

1. Abre Docker Desktop manualmente.
2. Espera a que diga "Engine running".
3. En terminal nueva, verifica:

```bat
docker version
docker info
```

4. Si falla, reinicia Docker Desktop.
5. Si sigue fallando, reinicia Windows.
6. Si usas WSL2, verifica que este habilitado en Docker Desktop settings.
7. Reintenta:

```bat
cd C:\Users\joter\IdeaProjects\demo
docker compose up -d
docker ps
```

## 8) Kafka sin Docker (opcion manual)

Si no quieres Docker, puedes ejecutar Kafka local manualmente.

Pasos generales:

1. Descargar Kafka binario desde Apache Kafka oficial.
2. Descomprimir, por ejemplo en `C:\tools\kafka`.
3. Crear un `KAFKA_CLUSTER_ID`.
4. Formatear storage KRaft.
5. Levantar broker en modo KRaft.

Ejemplo de comandos (PowerShell/cmd con scripts `.bat`):

```bat
cd C:\tools\kafka
bin\windows\kafka-storage.bat random-uuid
bin\windows\kafka-storage.bat format -t TU_CLUSTER_ID -c config\kraft\server.properties
bin\windows\kafka-server-start.bat config\kraft\server.properties
```

Despues, ajusta `spring.kafka.bootstrap-servers` de cada microservicio si no usas `localhost:9092`.

## 9) Compilar y levantar microservicios modulares

### 9.1 Compilar todo

Desde la raiz del repo:

```bat
cd C:\Users\joter\IdeaProjects\demo
mvnw.cmd clean package -DskipTests
```

### 9.2 Levantar cada modulo en una terminal distinta

Terminal 1:

```bat
cd C:\Users\joter\IdeaProjects\demo\order-service
..\mvnw.cmd spring-boot:run
```

Terminal 2:

```bat
cd C:\Users\joter\IdeaProjects\demo\inventory-service
..\mvnw.cmd spring-boot:run
```

Terminal 3:

```bat
cd C:\Users\joter\IdeaProjects\demo\notification-service
..\mvnw.cmd spring-boot:run
```

## 10) Prueba funcional completa

Crear pedido:

```bat
curl -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\":\"LAPTOP-001\",\"quantity\":2,\"customerEmail\":\"juan@email.com\"}"
```

Ver pedidos:

```bat
curl http://localhost:8081/api/orders
```

Ver inventario:

```bat
curl http://localhost:8082/api/inventory/LAPTOP-001
```

Ver notificaciones:

```bat
curl http://localhost:8083/api/notifications
```

## 11) DLQ: que es y como probarla

Que hace DLQ en este proyecto:

- Un listener falla (ejemplo: JSON invalido).
- Reintenta 3 veces con backoff de 1 segundo.
- Si sigue fallando, el mensaje va a `topic + .dlq`.

Probar DLQ con `order-events`:

```bat
docker exec -it kafka-broker /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic order-events
```

Escribe en consola:

```text
mensaje-invalido-para-dlq
```

Consumir DLQ:

```bat
docker exec -it kafka-broker /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic order-events.dlq --from-beginning --timeout-ms 10000
```

## 12) Estructura de carpetas (simplificada)

```text
demo/
  order-service/
  inventory-service/
  notification-service/
  docker-compose.yml
  ARCHITECTURE.md
  README.md
```

## 13) Ruta de aprendizaje recomendada

1. Ejecuta todo y prueba endpoints.
2. Sigue un evento extremo a extremo en logs.
3. Rompe un mensaje para ver DLQ en accion.
4. Lee `ARCHITECTURE.md` para entender ports/adapters por capa.
5. Repite cambiando una regla de dominio para ver impacto real.
