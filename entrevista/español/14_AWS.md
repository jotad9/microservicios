# ☁️ AWS — Lo esencial para la entrevista

> [← Volver al índice](./README.md)
>
> Tienes la certificación AWS Solutions Architect Associate — aquí tienes el enfoque práctico de esos mismos servicios aplicados a microservicios bancarios en producción, que es lo que realmente te van a preguntar.

---

## 🗺️ Mapa mental — cómo encajan los servicios en un microservicio bancario

```
                         [Route 53 + CloudFront]
                                  │
                          [Application Load Balancer]
                                  │
        ┌─────────────────────────┴─────────────────────────┐
        ▼                                                     ▼
   [EKS / ECS Fargate]                              [API Gateway + Lambda]
   payment-service (pods/tasks)                     validaciones puntuales,
        │                                            webhooks, cron jobs
        ├──▶ [RDS / Aurora]        → datos transaccionales (ACID)
        ├──▶ [ElastiCache Redis]   → idempotency keys, caché
        ├──▶ [MSK (Kafka managed)] → eventos de dominio
        ├──▶ [S3]                  → extractos, comprobantes, logs de auditoría
        ├──▶ [Secrets Manager]     → credenciales de BD, API keys
        └──▶ [CloudWatch / X-Ray]  → logs, métricas, tracing

   Todo dentro de una [VPC] con [Security Groups] + [IAM Roles]
```

---

## 1️⃣ IAM — la base de todo

**Lo que hay que saber decir en la entrevista:** la diferencia entre usuario, rol y política, y por qué en microservicios **nunca** usas credenciales de usuario.

```
Usuario (User)   → identidad para una persona. Tiene credenciales permanentes.
Rol (Role)       → identidad temporal que "se asume". Sin credenciales fijas.
Política (Policy)→ documento JSON que define qué acciones están permitidas.
```

**En microservicios: IAM Roles for Service Accounts (IRSA) en EKS**

```
❌ MAL: hardcodear AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY en el pod
✅ BIEN: el pod asume un IAM Role automáticamente vía Service Account de K8s
         → credenciales temporales, rotadas automáticamente, sin secretos en el código
```

```yaml
# ServiceAccount de K8s vinculado a un IAM Role (IRSA)
apiVersion: v1
kind: ServiceAccount
metadata:
  name: payment-service-sa
  annotations:
    eks.amazonaws.com/role-arn: arn:aws:iam::123456789:role/payment-service-role
```

```json
// Política IAM — principio de mínimo privilegio
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["s3:GetObject", "s3:PutObject"],
      "Resource": "arn:aws:s3:::bank-statements-bucket/*"
    },
    {
      "Effect": "Allow",
      "Action": ["secretsmanager:GetSecretValue"],
      "Resource": "arn:aws:secretsmanager:eu-west-1:123456789:secret:payment-db-*"
    }
  ]
}
```

> 💬 **Para el entrevistador:** *"Nunca uso Access Keys de IAM en un microservicio. En EKS uso IRSA para que el pod asuma un rol con credenciales temporales, y en EC2/Lambda uso el rol de instancia o de ejecución. Siempre con principio de mínimo privilegio — cada servicio solo tiene permisos sobre los recursos que realmente necesita."*

---

## 2️⃣ VPC — la red donde vive todo

```
VPC (10.0.0.0/16)
│
├── Subred pública (10.0.1.0/24)    → ALB, NAT Gateway
│     └── Internet Gateway
│
├── Subred privada app (10.0.2.0/24) → EKS nodes, payment-service
│     └── sale a internet vía NAT Gateway (para llamar APIs externas)
│
└── Subred privada datos (10.0.3.0/24) → RDS, ElastiCache, MSK
      └── SIN acceso a internet — solo alcanzable desde la subred de app
```

**Reglas clave que preguntan:**

| Concepto | Qué es |
|---|---|
| **Security Group** | Firewall a nivel de instancia/ENI. Stateful (si permites entrada, la respuesta sale sola) |
| **NACL** | Firewall a nivel de subred. Stateless (hay que permitir entrada Y salida explícitamente) |
| **NAT Gateway** | Permite salida a internet desde subred privada, sin permitir entrada |
| **VPC Peering / Transit Gateway** | Conectar VPCs entre sí (ej: VPC de producción con VPC del proveedor SWIFT) |
| **VPC Endpoint** | Acceso privado a servicios AWS (S3, DynamoDB) sin salir a internet |

```
Regla de oro en banca: la BD (RDS) NUNCA está en subred pública.
El microservicio tampoco necesita IP pública — solo el ALB la tiene.
```

---

## 3️⃣ Cómputo — EC2 vs ECS vs EKS vs Lambda

| | EC2 | ECS (Fargate) | EKS | Lambda |
|---|---|---|---|---|
| **Qué gestionas** | Todo (SO, parches, escalado) | Solo el contenedor | Contenedor + algo de K8s | Nada, solo el código |
| **Escalado** | Manual / Auto Scaling Group | Automático | HPA (como on-prem) | Automático e instantáneo |
| **Caso de uso banca** | Legacy, cargas muy específicas | Microservicios sin gestionar K8s | Microservicios (si ya usas K8s) | Validaciones puntuales, webhooks, cron |
| **Coste** | Pagas la instancia siempre | Pagas por task en ejecución | Pagas nodos + control plane | Pagas por invocación |
| **Cold start** | No aplica | No aplica | No aplica | Sí — importante en pagos síncronos |

**¿Por qué EKS en banca en vez de ECS?**
```
La mayoría de bancos ya tienen experiencia con Kubernetes on-prem o en otros
clouds. EKS permite portabilidad del mismo YAML de despliegue, evita
vendor lock-in, y el equipo no tiene que aprender un modelo mental nuevo.

ECS Fargate es más simple de operar pero menos portable.
```

**¿Cuándo NO usar Lambda para pagos?**
```
❌ Lambda para el flujo síncrono de "procesar pago" — el cold start (100-500ms)
   es inaceptable cuando prometes SLA de 50ms p99.
✅ Lambda SÍ para: validar un webhook de un proveedor, generar un PDF de
   extracto mensual, un cron que reconciles cuentas cada noche.
```

---

## 4️⃣ RDS / Aurora — la base de datos transaccional

```
RDS:    PostgreSQL/Oracle/MySQL gestionado. AWS gestiona parches, backups,
        failover. Tú sigues pensando en términos de motor de BD tradicional.

Aurora: Motor propio de AWS compatible con PostgreSQL/MySQL. Storage
        distribuido y desacoplado del cómputo — hasta 15 réplicas de
        lectura con latencia de replicación de milisegundos.
```

**Alta disponibilidad — lo que hay que saber explicar:**

```
Multi-AZ (RDS clásico):
  Instancia primaria en AZ-1, réplica síncrona en AZ-2 (standby, no sirve lecturas)
  Si AZ-1 cae → failover automático a AZ-2 en 60-120s

Aurora:
  6 copias de los datos repartidas en 3 AZs automáticamente
  Failover en <30s, y las réplicas de lectura SÍ sirven tráfico
  → mejor opción cuando necesitas escalar lecturas (ej: consultas de saldo)
```

```java
// Patrón típico: escritura al writer, lecturas al reader endpoint
@Bean
public DataSource writerDataSource() {
    return DataSourceBuilder.create()
        .url("jdbc:postgresql://payment-db.cluster-xxx.eu-west-1.rds.amazonaws.com:5432/payments")
        .build();
}

@Bean
public DataSource readerDataSource() {
    return DataSourceBuilder.create()
        .url("jdbc:postgresql://payment-db.cluster-ro-xxx.eu-west-1.rds.amazonaws.com:5432/payments")
        .build();
}
// Los GET de consulta de saldo van al reader → menos carga en el writer
```

> 💬 **Para el entrevistador:** *"Para datos financieros críticos uso RDS Multi-AZ o Aurora, según si necesito escalar lecturas. Aurora tiene failover más rápido y réplicas que sirven tráfico real, lo cual es útil para separar el tráfico de escritura (pagos) del de lectura (consultas de saldo, extractos)."*

---

## 5️⃣ S3 — almacenamiento de objetos

**Casos de uso reales en banca:**

| Caso | Detalle |
|---|---|
| Extractos y comprobantes PDF | Generados y almacenados, con URL firmada temporal para descarga |
| Logs de auditoría inmutables | Con Object Lock (WORM — Write Once Read Many) para cumplimiento regulatorio |
| Ficheros SWIFT/SEPA de entrada/salida | Bucket con lifecycle policy → Glacier tras 90 días |
| Data lake para analítica | Eventos de Kafka volcados a S3 vía Kinesis Firehose |

```java
// URL firmada temporal — el cliente descarga sin exponer el bucket
@Service
public class StatementService {
    private final S3Presigner presigner;

    public String getStatementDownloadUrl(String statementId) {
        GetObjectRequest request = GetObjectRequest.builder()
            .bucket("bank-statements")
            .key("statements/" + statementId + ".pdf")
            .build();

        PresignedGetObjectRequest presigned = presigner.presignGetObject(r -> r
            .signatureDuration(Duration.ofMinutes(15))  // expira en 15 min
            .getObjectRequest(request));

        return presigned.url().toString();
    }
}
```

**Object Lock para auditoría (WORM):**
```json
{
  "ObjectLockConfiguration": {
    "ObjectLockEnabled": "Enabled",
    "Rule": {
      "DefaultRetention": {
        "Mode": "COMPLIANCE",
        "Years": 7
      }
    }
  }
}
```
> Con modo `COMPLIANCE`, ni siquiera el usuario root de AWS puede borrar o modificar el objeto antes de que expire la retención. Es lo que exige un auditor para logs de transacciones.

**Clases de almacenamiento — cuándo cada una:**
```
S3 Standard        → acceso frecuente (últimos 90 días de extractos)
S3 Standard-IA     → acceso ocasional (3-12 meses)
S3 Glacier         → archivo a largo plazo (auditoría, 1-7 años)
S3 Glacier Deep Archive → retención regulatoria máxima, recuperación en horas
```

---

## 6️⃣ Lambda — cómputo sin servidor

```java
// Ejemplo: validar un webhook de un proveedor de pagos externo
public class WebhookValidatorHandler implements RequestHandler<APIGatewayProxyRequestEvent, APIGatewayProxyResponseEvent> {

    @Override
    public APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent event, Context context) {
        String signature = event.getHeaders().get("X-Signature");
        String payload = event.getBody();

        if (!signatureValidator.isValid(payload, signature)) {
            return response(401, "Invalid signature");
        }

        // Publica en SQS/EventBridge para que el resto del sistema lo procese
        sqsClient.sendMessage(SendMessageRequest.builder()
            .queueUrl(queueUrl)
            .messageBody(payload)
            .build());

        return response(200, "Accepted");
    }
}
```

**Cuándo Lambda SÍ tiene sentido en banca:**
- Validación de webhooks de proveedores externos (Stripe, proveedores SWIFT)
- Jobs programados (reconciliación nocturna, generación de informes)
- Procesamiento de eventos S3 (nuevo fichero SEPA subido → dispara validación)
- Transformaciones ligeras entre servicios (Kinesis → Lambda → destino)

**Cuándo NO:**
- Flujo síncrono de procesamiento de pagos con SLA estricto (cold start)
- Lógica de negocio compleja con muchas dependencias (mejor un microservicio)
- Procesos con estado o transacciones largas

---

## 7️⃣ Mensajería — SQS, SNS, EventBridge, MSK

```
SQS   → cola punto a punto. Un mensaje, un consumidor. Buffer entre servicios.
SNS   → pub/sub simple. Un mensaje, múltiples suscriptores (SQS, Lambda, email).
EventBridge → bus de eventos con routing por reglas. Integraciones entre
              sistemas y con SaaS de terceros.
MSK   → Kafka gestionado por AWS. Mismo Kafka que ya conoces, sin gestionar
        los brokers tú mismo.
```

**¿Cuándo MSK en vez de SQS/SNS?**
```
Si ya tienes arquitectura basada en Kafka (topics, particiones, consumer
groups, Schema Registry) → MSK es la migración natural a AWS sin rediseñar
nada. SQS/SNS son más simples pero no dan replay de eventos ni las garantías
de orden por partición que Kafka ofrece.
```

```java
// La configuración de Spring Kafka es CASI idéntica con MSK,
// solo cambia el bootstrap-servers y añades autenticación IAM
spring:
  kafka:
    bootstrap-servers: b-1.payment-cluster.xxx.kafka.eu-west-1.amazonaws.com:9098
    properties:
      security.protocol: SASL_SSL
      sasl.mechanism: AWS_MSK_IAM
      sasl.jaas.config: software.amazon.msk.auth.iam.IAMLoginModule required;
```

---

## 8️⃣ Secrets Manager vs Parameter Store

| | Secrets Manager | Parameter Store |
|---|---|---|
| **Coste** | De pago por secreto | Gratis (tier estándar) |
| **Rotación automática** | ✅ Nativa (RDS, etc.) | ❌ Manual |
| **Tamaño** | Hasta 64KB | Hasta 4KB (estándar) |
| **Caso de uso** | Contraseñas de BD, API keys de terceros | Configuración no rotable, feature flags |

```java
@Configuration
public class SecretsConfig {

    @Bean
    public String dbPassword(SecretsManagerClient client) {
        GetSecretValueResponse secret = client.getSecretValue(
            GetSecretValueRequest.builder().secretId("payment-service/db-password").build());
        return secret.secretString();
    }
}
```

> En la práctica, muchos equipos usan **Vault** (ver [`02_JAVA_SPRING.md`](./02_JAVA_SPRING.md)) por encima de AWS para tener un único punto de gestión de secretos multi-cloud. Pero cuando el stack es 100% AWS, Secrets Manager con rotación automática de RDS es la opción más directa.

---

## 9️⃣ Observabilidad — CloudWatch y X-Ray

```
CloudWatch Logs    → logs centralizados (equivalente a lo que Loki hace on-prem)
CloudWatch Metrics → métricas de infraestructura (CPU, memoria, conexiones)
CloudWatch Alarms  → alertas basadas en umbrales
X-Ray              → distributed tracing (equivalente AWS de Jaeger/Tempo)
```

```java
// Spring Boot con Micrometer puede publicar directamente a CloudWatch
management:
  metrics:
    export:
      cloudwatch:
        namespace: payment-service
        step: 1m
```

> En la práctica en banca conviven ambos mundos: CloudWatch para lo nativo de AWS (RDS, ALB, Lambda) y el stack Prometheus/Grafana (ver [`08_RENDIMIENTO.md`](./08_RENDIMIENTO.md)) para las métricas de aplicación, porque da más control sobre dashboards y PromQL.

---

## 🔟 Alta disponibilidad y disaster recovery — lo que preguntan en banca

```
RTO (Recovery Time Objective)  → cuánto tiempo tarda el sistema en volver a operar
RPO (Recovery Point Objective) → cuántos datos puedes permitirte perder
```

**Estrategias de DR, de menor a mayor coste:**

| Estrategia | RTO | RPO | Coste |
|---|---|---|---|
| **Backup & Restore** | Horas | Horas | 💰 |
| **Pilot Light** | Minutos-horas | Minutos | 💰💰 |
| **Warm Standby** | Minutos | Segundos | 💰💰💰 |
| **Multi-Site Active-Active** | ~0 | ~0 | 💰💰💰💰 |

```
En banca, los sistemas core de pagos suelen requerir Warm Standby o
Active-Active entre regiones — el RTO/RPO lo marca el regulador
(Banco de España exige planes de continuidad de negocio documentados).

Ejemplo real: Aurora Global Database replica entre eu-west-1 (Irlanda)
y eu-south-2 (España) con lag de replicación < 1 segundo.
```

---

## 📌 Guión completo para la entrevista

> *"Para microservicios en AWS uso EKS porque ya teníamos experiencia con Kubernetes y evita vendor lock-in. Cada pod asume un IAM Role vía IRSA — nunca hardcodeo Access Keys. Los datos transaccionales van a Aurora Multi-AZ, con réplicas de lectura para separar el tráfico de consulta del de escritura. Para eventos de dominio uso MSK, que es el mismo Kafka que ya conocemos pero gestionado. Los secretos —contraseñas de BD, API keys— van a Secrets Manager con rotación automática. Para observabilidad combino CloudWatch para métricas de infraestructura nativa con Prometheus/Grafana para métricas de aplicación, y X-Ray para tracing distribuido cuando no uso ya OpenTelemetry. Y todo dentro de una VPC con las bases de datos en subred privada, sin acceso directo a internet — el único punto de entrada es el ALB."*

---

## ✅ Checklist rápido antes de la entrevista

- [ ] Explicar IAM Role vs User vs Policy, y por qué en microservicios usas roles
- [ ] Diferencia entre Security Group y NACL
- [ ] EC2 vs ECS vs EKS vs Lambda — cuándo cada uno
- [ ] RDS Multi-AZ vs Aurora — failover y réplicas de lectura
- [ ] S3 Object Lock (WORM) para cumplimiento regulatorio
- [ ] Cuándo Lambda SÍ y cuándo NO en un flujo de pagos
- [ ] MSK como Kafka gestionado — misma arquitectura, sin gestionar brokers
- [ ] RTO/RPO y las 4 estrategias de disaster recovery
