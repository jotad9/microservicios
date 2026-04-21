# Microservicios con Kafka + Kubernetes

Guia principal del proyecto para ejecutar, entender y aprender la arquitectura paso a paso.

## Indice

- [Vista general](#vista-general)
- [Arquitectura en 1 minuto](#arquitectura-en-1-minuto)
- [Prerequisitos](#prerequisitos)
- [Quick start local](#quick-start-local)
- [Pruebas API](#pruebas-api)
- [Notificaciones vacias: por que pasa](#notificaciones-vacias-por-que-pasa)
- [DLQ](#dlq)
- [Documentacion complementaria](#documentacion-complementaria)

## Vista general

| Componente | Puerto | Rol |
|---|---:|---|
| `order-service` | 8081 | Crea pedidos y publica `order-events` |
| `inventory-service` | 8082 | Reserva stock y publica `inventory-events` |
| `notification-service` | 8083 | Consume eventos y guarda notificaciones |
| Kafka | 9092 | Bus de eventos |

Topics principales:

- `order-events`
- `inventory-events`

Topics de errores (DLQ):

- `order-events.dlq`
- `inventory-events.dlq`

## Arquitectura

- `order-service` publica pedidos en Kafka.
- `inventory-service` consume esos pedidos, valida stock y publica resultado.
- `notification-service` escucha ambos topics y genera notificaciones.

Stack:

- Spring Boot
- Kafka en modo KRaft
- Arquitectura Hexagonal (Ports and Adapters)
- Kubernetes con Kustomize

## Prerequisitos

- Java 17+
- Docker Desktop
- Kubernetes local (Docker Desktop Kubernetes, Minikube o kind)
- `kubectl`

## Quick start local

### 1) Construir imagenes

```bat
cd C:\Users\joter\IdeaProjects\demo
docker build -f order-service\Dockerfile -t demo/order-service:local .
docker build -f inventory-service\Dockerfile -t demo/inventory-service:local .
docker build -f notification-service\Dockerfile -t demo/notification-service:local .
```

### 2) Desplegar en Kubernetes

```bat
kubectl apply -k k8s/overlays/local
kubectl get pods -n demo -w
```

### 3) Exponer puertos en local

```bat
kubectl port-forward -n demo svc/order-service 8081:8081
```

```bat
kubectl port-forward -n demo svc/inventory-service 8082:8082
```

```bat
kubectl port-forward -n demo svc/notification-service 8083:8083
```

## Pruebas API

### Con `curl.exe` (cmd o PowerShell)

```bat
curl.exe -X POST http://localhost:8081/api/orders -H "Content-Type: application/json" -d "{\"productId\":\"LAPTOP-001\",\"quantity\":1,\"customerEmail\":\"test@email.com\"}"
curl.exe http://localhost:8081/api/orders
curl.exe http://localhost:8082/api/inventory/LAPTOP-001
curl.exe http://localhost:8083/api/notifications
```

### Con PowerShell

```powershell
Invoke-RestMethod -Method POST -Uri "http://localhost:8081/api/orders" -ContentType "application/json" -Body '{"productId":"LAPTOP-001","quantity":1,"customerEmail":"test@email.com"}'
Invoke-RestMethod -Method GET -Uri "http://localhost:8083/api/notifications"
```

## Notificaciones vacias: por que pasa

Causas habituales:

1. `notification-service` arranco despues de publicar eventos.
2. Kafka no estaba disponible en ese momento.
3. El mensaje fallo en consumo y fue a DLQ.

Diagnostico rapido:

```bat
kubectl logs -n demo deploy/notification-service --tail=200
kubectl logs -n demo deploy/inventory-service --tail=200
kubectl logs -n demo deploy/order-service --tail=200
```

## DLQ

Cuando un listener falla varias veces, el evento se envia a `*.dlq` para no bloquear el flujo principal.

Ejemplo (entorno Docker de Kafka):

```bat
docker exec -it kafka-broker /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic order-events
```

Publica un mensaje invalido y luego consume:

```bat
docker exec -it kafka-broker /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic order-events.dlq --from-beginning --timeout-ms 10000
```


## Documentacion complementaria

- Arquitectura: `ARCHITECTURE.md`
- Kubernetes paso a paso: `k8s/README.md`

## Limpieza

```bat
kubectl delete -k k8s/overlays/local
```
