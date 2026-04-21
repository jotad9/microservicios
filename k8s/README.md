# Kubernetes en este proyecto

Guia visual y practica para aprender Kubernetes desde cero con este repo.

## Indice rapido

- [Que es Kubernetes](#que-es-kubernetes)
- [Por que usar Kubernetes](#por-que-usar-kubernetes)
- [Conceptos clave](#conceptos-clave)
- [Como esta organizado este repo](#como-esta-organizado-este-repo)
- [Inicio rapido](#inicio-rapido)
- [Comandos tipicos](#comandos-tipicos)
- [Problemas frecuentes](#problemas-frecuentes)
- [Buenas practicas](#buenas-practicas)

## Que es Kubernetes

Kubernetes (K8s) es una plataforma para ejecutar contenedores de forma automatizada.

En simple: en vez de arrancar servicios "a mano", describes en YAML como quieres el sistema y Kubernetes se encarga de mantenerlo funcionando.

## Por que usar Kubernetes

| Sin Kubernetes | Con Kubernetes |
|---|---|
| Arranque manual de contenedores | Despliegue declarativo con YAML |
| Recuperacion manual ante fallos | Autorestart y autoreconciliacion |
| Escalado manual complejo | Escalado con un comando |
| Dificil operar muchos servicios | Operacion estandar para microservicios |

## Conceptos clave

| Recurso | Que hace | Ejemplo en este repo |
|---|---|---|
| `Pod` | Unidad minima de ejecucion | Pod de `order-service` |
| `Deployment` | Controla replicas y actualizaciones | `k8s/base/order-service.yaml` |
| `Service` | Da red estable dentro del cluster | `order-service`, `kafka` |
| `Namespace` | Separa recursos por proyecto | `demo` |
| `ConfigMap` | Configuracion no sensible | `SPRING_KAFKA_BOOTSTRAP_SERVERS` |

## 4) Como se aplica en este repo

Estructura:

- `k8s/base`: recursos base (`namespace`, `kafka`, `services`, `deployments`).
- `k8s/overlays/local`: adaptacion para local (imagenes `demo/*:local`).

Recursos principales:

- `k8s/base/namespace.yaml`
- `k8s/base/app-configmap.yaml`
- `k8s/base/kafka.yaml`
- `k8s/base/order-service.yaml`
- `k8s/base/inventory-service.yaml`
- `k8s/base/notification-service.yaml`

## 5) Requisitos

- Kubernetes local (Docker Desktop Kubernetes, Minikube o kind)
- `kubectl`
- `docker`

## 6) Flujo de trabajo tipico en Kubernetes

1. Construir imagenes.
2. Aplicar manifiestos.
3. Verificar pods y servicios.
4. Leer logs y diagnosticar.
5. Probar endpoints.
6. Escalar o actualizar si hace falta.

## 7) Comandos tipicos que debes conocer

### Ver estado general

```bat
kubectl get ns
kubectl get pods -n demo
kubectl get svc -n demo
kubectl get deploy -n demo
```

### Ver detalle de un recurso (muy util para errores)

```bat
kubectl describe pod -n demo <nombre-del-pod>
kubectl describe deploy -n demo order-service
```

### Ver logs

```bat
kubectl logs -n demo deploy/order-service --tail=200
kubectl logs -n demo deploy/inventory-service --tail=200
kubectl logs -n demo deploy/notification-service --tail=200
kubectl logs -n demo deploy/kafka --tail=200
```

### Entrar a un contenedor

```bat
kubectl exec -it -n demo deploy/order-service -- sh
```

### Escalar replicas

```bat
kubectl scale deploy/order-service -n demo --replicas=2
kubectl get pods -n demo -l app=order-service
```

### Reaplicar cambios

```bat
kubectl apply -k k8s/overlays/local
```

### Borrar despliegue

```bat
kubectl delete -k k8s/overlays/local
```

## 8) Despliegue local paso a paso

Desde la raiz del proyecto:

```bat
cd C:\Users\joter\IdeaProjects\demo
docker build -f order-service\Dockerfile -t demo/order-service:local .
docker build -f inventory-service\Dockerfile -t demo/inventory-service:local .
docker build -f notification-service\Dockerfile -t demo/notification-service:local .
kubectl apply -k k8s/overlays/local
kubectl get pods -n demo -w
```

Cuando todo este `Running`, expone servicios en tu maquina con 3 terminales:

```bat
kubectl port-forward -n demo svc/order-service 8081:8081
```

```bat
kubectl port-forward -n demo svc/inventory-service 8082:8082
```

```bat
kubectl port-forward -n demo svc/notification-service 8083:8083
```

## 9) Errores comunes y como resolverlos

### `ImagePullBackOff` o `ErrImagePull`

La imagen no existe con ese nombre/tag.

Solucion:

```bat
docker images | findstr demo/
kubectl describe pod -n demo <pod-con-error>
```

### `CrashLoopBackOff`

La app arranca y se cae.

Solucion:

```bat
kubectl logs -n demo <pod-con-error> --previous
kubectl logs -n demo <pod-con-error>
```

### Puerto ocupado en tu PC al hacer port-forward

Solucion: cambia puerto local, por ejemplo:

```bat
kubectl port-forward -n demo svc/order-service 18081:8081
```

### Kubernetes no aplica manifiestos

Revisa contexto activo:

```bat
kubectl config current-context
kubectl cluster-info
```

## 10) Buenas practicas iniciales

- Usa `namespace` por proyecto.
- No pongas secretos en `ConfigMap` (usa `Secret`).
- Mantiene YAML simple al principio.
- Siempre revisa `logs` y `describe` antes de cambiar codigo.
- Versiona tus manifiestos junto al codigo (como en este repo).

## 11) Mini glosario rapido

- `Cluster`: conjunto de nodos Kubernetes.
- `Node`: maquina que ejecuta pods.
- `Pod`: instancia en ejecucion de tu contenedor.
- `Replica`: copias del mismo pod.
- `Manifest`: archivo YAML declarativo.

