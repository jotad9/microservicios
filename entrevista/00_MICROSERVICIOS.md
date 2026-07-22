# 🧩 Microservicios vs Monolito — Los fundamentos que TODOS preguntan primero

> [← Volver al índice](./README.md)
>
> ⚠️ **Por qué existe este archivo:** el resto de la guía (`01_ARQUITECTURA.md`) va directo
> a patrones avanzados (Hexagonal, Saga, CQRS). Pero en la entrevista, ANTES de esos patrones,
> te preguntan lo básico: "¿qué es un microservicio?", "¿por qué no seguir con un monolito?".
> Si fallas aquí, da igual lo bien que expliques Saga después. Este archivo cubre esa base.

---

## 1️⃣ "¿Qué es un microservicio?"

### La definición que debes dar

> Un **microservicio** es una unidad de despliegue **pequeña, independiente y autónoma**
> que implementa una funcionalidad de negocio concreta (un "bounded context"), tiene
> **su propia base de datos**, se puede desplegar por separado del resto, y se comunica
> con otros servicios mediante APIs (REST, gRPC) o mensajería (Kafka).

### Las 5 características que SIEMPRE debes mencionar

```
1. RESPONSABILIDAD ÚNICA     → Un servicio = un dominio de negocio (payment-service, 
                                 account-service, fraud-service...)

2. BASE DE DATOS PROPIA      → Nadie más puede tocar la BD de payment-service 
                                 directamente. Solo a través de su API.

3. DESPLIEGUE INDEPENDIENTE  → Puedes desplegar fraud-service sin tocar payment-service. 
                                 Sin coordinar releases de 20 equipos a la vez.

4. ESCALADO INDEPENDIENTE    → Si fraud-service recibe mucho tráfico en Black Friday, 
                                 escalas SOLO ese servicio (más pods), no todo el sistema.

5. TECNOLOGÍA INDEPENDIENTE  → payment-service puede ser Java/Spring Boot, 
                                 fraud-service puede ser Python con ML, cada uno 
                                 elige su stack (aunque en banca suele estandarizarse).
```

### Ejemplo visual — Banco dividido en microservicios

```
┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐
│  account-   │  │  payment-   │  │   fraud-    │  │notification-│
│  service    │  │  service    │  │  service    │  │  service    │
│             │  │             │  │             │  │             │
│  BD propia  │  │  BD propia  │  │  BD propia  │  │  BD propia  │
│  (Oracle)   │  │  (Oracle)   │  │  (MongoDB)  │  │  (PostgreSQL)│
└─────────────┘  └─────────────┘  └─────────────┘  └─────────────┘
       │                │                │                │
       └────────────────┴────────────────┴────────────────┘
                    Se comunican por REST / Kafka
                    NUNCA acceden a la BD del otro directamente
```

---

## 2️⃣ "¿Qué es un monolito? ¿En qué se diferencia de un microservicio?"

### La definición que debes dar

> Un **monolito** es una aplicación donde **todo el código vive en un único desplegable**
> (un WAR/JAR): la lógica de cuentas, pagos, fraude y notificaciones están en el MISMO
> proceso, comparten la MISMA base de datos, y se despliegan TODOS JUNTOS cada vez.

### Tabla comparativa completa (la pregunta más típica)

| Aspecto | Monolito | Microservicios |
|---|---|---|
| **Despliegue** | Todo junto, un solo artefacto | Independiente, servicio por servicio |
| **Base de datos** | Una única BD compartida | Una BD por servicio |
| **Escalado** | Escalas TODA la app (aunque solo 1 módulo lo necesite) | Escalas SOLO el servicio que lo necesita |
| **Tecnología** | Un único stack para todo | Cada servicio puede elegir su stack |
| **Comunicación interna** | Llamadas a métodos Java (in-process, rápido) | Llamadas de red (HTTP/Kafka, más lento) |
| **Complejidad inicial** | ✅ Baja (todo en un sitio) | ❌ Alta (red, service discovery, tracing distribuido) |
| **Complejidad a escala** | ❌ Alta (código acoplado, "big ball of mud") | ✅ Menor (cada equipo dueño de su servicio) |
| **Testing** | ✅ Más simple (todo en el mismo proceso) | ❌ Más complejo (mocks, contract testing) |
| **Transacciones** | ✅ ACID nativo (una sola BD) | ❌ Requiere Saga (no hay transacción distribuida real) |
| **Fallo de un módulo** | ❌ Puede tumbar TODA la app | ✅ Aislado (con Circuit Breaker) |
| **Equipos** | Un equipo grande, o varios pisándose el código | Equipos pequeños, dueños de su servicio (Conway's Law) |
| **Tiempo de arranque** | Lento si la app es grande | Rápido (cada servicio es pequeño) |
| **Latencia** | ✅ Baja (todo en memoria) | ❌ Mayor (llamadas de red entre servicios) |

### Ejemplo de código — la diferencia real

```java
// ═══════════════════════════════════════════════════════
// MONOLITO: todo en el mismo proceso, llamada a método directa
// ═══════════════════════════════════════════════════════
@Service
public class OrderService {
    @Autowired
    private PaymentService paymentService;    // ← mismo JAR, mismo proceso
    @Autowired
    private InventoryService inventoryService; // ← mismo JAR, mismo proceso
    
    @Transactional  // ← UNA transacción ACID cubre TODO
    public void createOrder(Order order) {
        inventoryService.reserveStock(order);   // llamada a método Java, ~microsegundos
        paymentService.charge(order);            // llamada a método Java, misma transacción
        // Si algo falla, ROLLBACK de TODO automáticamente (misma BD)
    }
}

// ═══════════════════════════════════════════════════════
// MICROSERVICIOS: llamada de RED, sin transacción compartida
// ═══════════════════════════════════════════════════════
@Service
public class OrderService {  // vive en order-service, proceso SEPARADO
    @Autowired
    private RestClient paymentServiceClient;    // ← llamada HTTP a OTRO servicio
    @Autowired
    private RestClient inventoryServiceClient;  // ← llamada HTTP a OTRO servicio
    
    public void createOrder(Order order) {
        // Llamada de RED (milisegundos, puede fallar por timeout, red caída...)
        inventoryServiceClient.post().uri("/reserve").body(order).retrieve();
        
        // Llamada de RED a OTRO servicio con SU PROPIA base de datos
        paymentServiceClient.post().uri("/charge").body(order).retrieve();
        
        // Si falla el segundo paso, el primero YA se comprometió (no hay rollback automático)
        // → aquí es donde necesitas el patrón SAGA (ver 01_ARQUITECTURA.md)
    }
}
```

---

## 3️⃣ "¿Por qué migrarías (o no) un monolito a microservicios?"

### Ventajas reales de microservicios (lo que dirías a favor)

```
✅ Escalado independiente     → Black Friday: escalas payment-service x10, 
                                  no toda la app
✅ Despliegues independientes → Un bug en notification-service no bloquea 
                                  el release de payment-service
✅ Equipos autónomos          → Cada equipo despliega cuando quiere, sin 
                                  coordinar con los demás
✅ Resiliencia                → Si fraud-service cae, payment-service sigue 
                                  funcionando (con fallback)
✅ Tecnología adecuada        → fraud-service puede usar Python/ML sin 
                                  forzar a todo el sistema
```

### Desventajas reales (lo que un entrevistador senior espera que sepas)

```
❌ Complejidad operacional    → Necesitas Kubernetes, service discovery, 
                                  tracing distribuido (Jaeger/Zipkin), 
                                  API Gateway, todo esto NO existe en un monolito

❌ Latencia de red            → Una operación que en el monolito era una 
                                  llamada a método (microsegundos) ahora es 
                                  una llamada HTTP (milisegundos)

❌ Transacciones distribuidas → No hay ACID entre servicios. Necesitas Saga 
                                  con compensaciones, que es MÁS COMPLEJO 
                                  que un simple @Transactional

❌ Testing más difícil        → Necesitas mocks, contract testing (Pact), 
                                  entornos de integración con Testcontainers

❌ Consistencia eventual      → Los datos entre servicios NO están sincronizados 
                                  al instante, hay un delay (ver 04_IDEMPOTENCIA.md)

❌ Debugging más difícil      → Un error puede venir de CUALQUIERA de 10 
                                  servicios, necesitas tracing distribuido

❌ Coste de infraestructura   → Más servicios = más pods = más recursos 
                                  (aunque cada uno sea pequeño)
```

### La respuesta madura para el entrevistador

> 💬 *"Los microservicios NO son gratis. No los usaría solo porque están de moda. La
> pregunta correcta es: ¿mi equipo va a crecer mucho? ¿Diferentes partes del sistema
> tienen necesidades de escalado muy distintas? ¿Necesito desplegar partes del sistema
> de forma independiente? Si la respuesta es sí, los microservicios compensan su
> complejidad operacional. Si tengo un equipo pequeño y una app que no necesita
> escalar de forma diferenciada, un monolito bien diseñado (modular, con bounded
> contexts claros) es más simple y más rápido de desarrollar. De hecho, muchas empresas
> empiezan con un 'monolito modular' y extraen microservicios solo cuando el dolor
> real aparece — esto se llama 'Monolith First'."*

---

## 4️⃣ "¿Qué es un 'monolito modular' y por qué a veces es mejor empezar así?"

```java
// Monolito MODULAR: un solo desplegable, pero con separación clara de dominios
// (preparado para poder extraerse a microservicios en el futuro si hace falta)

monolith/
├── payment-module/       ← paquete Java separado, con su propia interfaz pública
│   ├── PaymentService.java
│   └── internal/         ← todo lo interno, NO accesible desde otros módulos
├── account-module/
│   ├── AccountService.java
│   └── internal/
├── fraud-module/
│   ├── FraudService.java
│   └── internal/

// Los módulos se comunican por INTERFACES bien definidas, NO acceden a las
// tablas internas de otros módulos directamente (aunque compartan la misma BD física)

// Si en el futuro fraud-module necesita escalar por separado,
// YA tiene una interfaz clara → extraerlo a microservicio es más fácil
```

> **Martin Fowler lo llama "Monolith First":** empieza con un monolito bien modularizado,
> y extrae microservicios solo cuando tengas evidencia real de que lo necesitas
> (no por adelantado, "por si acaso").

---

## 5️⃣ "¿Cómo migrarías un monolito legacy a microservicios sin parar el negocio?"

### Patrón Strangler Fig (Estrangulador) — MUY preguntado en banca

```
El nombre viene de una planta que crece alrededor de un árbol y lo va
"estrangulando" hasta reemplazarlo completamente, sin que el árbol muera de golpe.

PASO 1: Monolito legacy sigue funcionando al 100%
┌─────────────────────────────┐
│      MONOLITO LEGACY        │  ← todo el tráfico pasa por aquí
│  (accounts, payments, fraud)│
└─────────────────────────────┘

PASO 2: Pones un API Gateway delante, extraes el PRIMER módulo (el menos riesgoso)
┌──────────────┐     ┌─────────────────────────┐
│ API Gateway  │────▶│   MONOLITO LEGACY        │
│ (enrutador)  │     │  (accounts, payments)    │
└──────┬───────┘     └─────────────────────────┘
       │
       └──────────▶  ┌─────────────────┐
                      │  fraud-service   │  ← NUEVO microservicio
                      │  (ya migrado)    │
                      └─────────────────┘

PASO 3: Repites con el siguiente módulo, poco a poco
┌──────────────┐     ┌─────────────────────────┐
│ API Gateway  │────▶│   MONOLITO LEGACY        │
│              │     │  (solo accounts ya)      │
└──────┬───────┘     └─────────────────────────┘
       │
       ├──────────▶  ┌─────────────────┐
       │              │  fraud-service   │
       │              └─────────────────┘
       └──────────▶  ┌─────────────────┐
                      │ payment-service  │  ← segundo módulo migrado
                      └─────────────────┘

PASO 4: El monolito queda "vacío" (estrangulado) y se apaga
```

**Por qué es la respuesta correcta en banca:**
> *"En banca no puedes 'parar el sistema y reescribirlo' — hay dinero real en juego 24/7.
> El patrón Strangler Fig permite migrar módulo a módulo, con el monolito y los nuevos
> microservicios funcionando EN PARALELO durante meses o años, redirigiendo tráfico
> progresivamente con un API Gateway. Empiezo por el módulo de MENOR riesgo y MAYOR
> valor (ej: notificaciones), no por el core de pagos."*

---

## 6️⃣ Componentes de una arquitectura de microservicios (piezas que faltan)

### API Gateway — la puerta de entrada única

```
Sin API Gateway:
Cliente → conoce las IPs/URLs de 10 microservicios diferentes ❌ (frágil, inseguro)

Con API Gateway:
Cliente → UN SOLO punto de entrada → el Gateway enruta internamente

┌─────────┐      ┌──────────────┐      ┌─────────────────┐
│ Cliente │─────▶│ API Gateway  │─────▶│ account-service  │
└─────────┘      │ (Kong/Zuul/  │─────▶│ payment-service  │
                  │  Spring      │─────▶│ fraud-service    │
                  │  Cloud       │
                  │  Gateway)    │
                  └──────────────┘
```

**Responsabilidades del API Gateway:**
```
✅ Enrutamiento     → /accounts/** va a account-service, /payments/** a payment-service
✅ Autenticación    → valida el JWT UNA vez, no en cada microservicio
✅ Rate limiting    → protege el backend de abuso
✅ Load balancing   → reparte tráfico entre réplicas de un servicio
✅ Circuit breaking → puede cortar tráfico a un servicio caído
✅ Logging central  → punto único para trazar todas las peticiones entrantes
```

### Service Discovery — cómo se encuentran los servicios entre sí

```
Problema: en Kubernetes, los pods de payment-service pueden tener
IPs distintas cada vez que se reinician. ¿Cómo sabe order-service
dónde está payment-service AHORA MISMO?

Solución: Service Discovery (Eureka, Consul, o el DNS interno de Kubernetes)

order-service pregunta: "¿dónde está payment-service?"
Service Registry responde: "está en estas 3 IPs: 10.0.1.5, 10.0.1.8, 10.0.1.12"
order-service elige una (load balancing) y hace la llamada

// En Kubernetes, esto es MÁS SIMPLE: usas el nombre del Service de K8s
// y el DNS interno resuelve automáticamente a un pod disponible
RestClient client = RestClient.create("http://payment-service");  
// K8s resuelve "payment-service" automáticamente, sin Eureka necesario
```

### Config Server — configuración centralizada

```
Problema: 20 microservicios, cada uno con su application.yml.
Si cambias una URL de BD, ¿tienes que redesplegar los 20?

Solución: Spring Cloud Config Server centraliza la configuración
en un repositorio Git, y los servicios la leen al arrancar (o en caliente)

┌─────────────────┐
│  Config Server   │──── lee de ────▶  Git repo (application.yml de cada servicio)
└────────┬─────────┘
         │
   ┌─────┼─────┬─────────┐
   ▼     ▼     ▼         ▼
account payment fraud  notification
-service -service -service -service
```

### Service Mesh (Istio/Linkerd) — mención rápida (nivel avanzado)

```
En sistemas MUY grandes, un Service Mesh añade una capa de "sidecar" 
(proxy) a cada pod que gestiona automáticamente:
- mTLS entre servicios (seguridad)
- Retry, timeout, circuit breaking (sin código en la app)
- Observabilidad (métricas automáticas de cada llamada)

Ya mencionado en 07_SEGURIDAD.md para mTLS. Solo menciona que existe
si te preguntan "cómo gestionarías mTLS a gran escala" — no necesitas
dominarlo a fondo para un puesto medio/senior.
```

---

## 7️⃣ "¿Qué es 'Database per Service' y por qué es tan importante?"

### La regla de oro de microservicios

```
❌ PROHIBIDO: dos microservicios accediendo a la MISMA tabla de BD directamente

payment-service ──┐
                   ├──▶  [ MISMA BASE DE DATOS ]  ❌ ACOPLAMIENTO FUERTE
fraud-service ─────┘

Si cambias una columna que payment-service usa, fraud-service se rompe
sin que nadie lo sepa hasta producción. Es un monolito disfrazado de microservicios.

✅ CORRECTO: cada servicio con su propia BD, comunicación solo por API/eventos

payment-service ──▶ [BD payment]
       │ (publica evento Kafka: PaymentProcessed)
       ▼
fraud-service ──▶ [BD fraud]  (mantiene su PROPIA copia de los datos que necesita)
```

### El problema que esto crea (y cómo se resuelve)

```java
// Pregunta trampa: "Si cada servicio tiene su propia BD, 
// ¿cómo hago una consulta que necesita datos de VARIOS servicios?"

// ❌ NO: hacer JOIN entre bases de datos de servicios distintos (imposible/antipatrón)

// ✅ SOLUCIÓN 1: API Composition — el cliente (o un servicio agregador) 
//    llama a varios servicios y combina los resultados
public OrderDetails getOrderDetails(String orderId) {
    Order order = orderServiceClient.get(orderId);
    Payment payment = paymentServiceClient.getByOrderId(orderId);
    Shipment shipment = shipmentServiceClient.getByOrderId(orderId);
    return new OrderDetails(order, payment, shipment);  // combinar en memoria
}

// ✅ SOLUCIÓN 2: CQRS con vista materializada — un servicio de "lectura" 
//    mantiene una copia desnormalizada actualizada vía eventos Kafka
//    (ya cubierto en 01_ARQUITECTURA.md, Pregunta 4)
```

---

## 8️⃣ Preguntas trampa que hacen en banca (Santander, BBVA, CaixaBank)

### "¿Cuántos microservicios tendría un banco típico?"

> No hay un número mágico. La clave es el tamaño del **bounded context** (dominio de
> negocio), no un número arbitrario. Ejemplos típicos: account-service, payment-service,
> card-service, loan-service, fraud-service, notification-service, customer-service,
> kyc-service (Know Your Customer)... La regla de Amazon es "two-pizza team": un equipo
> que se pueda alimentar con 2 pizzas (6-8 personas) debería poder mantener sus servicios.

### "¿Qué pasa si dos microservicios necesitan la MISMA entidad, como 'Account'?"

> Cada servicio mantiene SU PROPIA versión de "Account" con solo los campos que
> necesita (esto se llama a veces "Bounded Context" de Domain-Driven Design).
> `account-service` tiene el Account completo (IBAN, saldo, historial...).
> `fraud-service` solo necesita accountId + balance + país, así que su "Account"
> es un objeto mucho más pequeño, sincronizado vía eventos Kafka. No es duplicación
> mala — es autonomía de servicio.

### "Si tuvieras que elegir HOY: ¿monolito o microservicios para un proyecto nuevo?"

> Respuesta honesta y madura: *"Depende del contexto. Para un producto nuevo con
> equipo pequeño y requisitos aún inciertos, empezaría con un monolito MODULAR bien
> diseñado — es más rápido de iterar y no pago el coste operacional de microservicios
> que aún no necesito. Extraería microservicios cuando tenga evidencia real: un módulo
> que necesita escalar diferente, un equipo que necesita autonomía de despliegue, o
> un dominio que se ha vuelto muy complejo. Para un banco YA establecido con equipos
> grandes y necesidades de escalado muy dispares (pagos vs. reporting, por ejemplo),
> microservicios tiene mucho más sentido desde el principio."*

### "¿Cómo pruebas (testing) un sistema de microservicios?"

```
Niveles de testing (pirámide de testing distribuido):

1. Unit tests          → cada servicio, aislado (JUnit + Mockito)
2. Contract testing    → Pact: verifica que el contrato entre servicios 
                          no se rompe SIN necesitar levantar todo el sistema
3. Integration tests   → Testcontainers: levanta BD/Kafka real en Docker 
                          para el servicio bajo test
4. End-to-end tests    → el sistema COMPLETO desplegado en un entorno de test
                          (pocos, son lentos y frágiles — solo los casos críticos)

// Ver 09_TESTING_DEVOPS.md para más detalle de Testcontainers y Pact
```

---

## 🎤 Guion de cierre — cómo estructurar la respuesta completa

Si te preguntan "Explícame microservicios" de forma abierta, esta es la estructura ganadora:

```
1. DEFINICIÓN (10 segundos)
   "Un microservicio es una unidad de despliegue independiente, con su propia 
   BD, que implementa un dominio de negocio concreto."

2. CONTRASTE con monolito (15 segundos)
   "A diferencia de un monolito donde todo comparte proceso y BD, cada 
   microservicio se despliega y escala independientemente."

3. TRADE-OFFS honestos (20 segundos)
   "Gano escalado independiente y equipos autónomos, pero pago con complejidad 
   operacional: necesito service discovery, tracing distribuido, y en lugar 
   de transacciones ACID uso el patrón Saga."

4. EJEMPLO CONCRETO de banca (15 segundos)
   "En un banco, separaría account-service, payment-service y fraud-service, 
   cada uno con su BD, comunicándose por Kafka para eventos como 
   PaymentProcessed, y usando un API Gateway como único punto de entrada."

5. MADUREZ (10 segundos, opcional pero suma mucho)
   "No los usaría por moda — si el equipo es pequeño y el dominio no lo 
   justifica, un monolito modular bien diseñado es más simple y más rápido."
```

**Esto en 70 segundos demuestra conocimiento técnico + criterio de negocio — exactamente
lo que busca un entrevistador senior en Santander.** 💪

---

## 📌 Checklist final — Antes de la entrevista

- [ ] Puedo definir "microservicio" en una frase sin titubear
- [ ] Sé dar 5 diferencias claras entre monolito y microservicios (tabla)
- [ ] Sé nombrar 3 ventajas Y 3 desventajas reales de microservicios (sin sesgo)
- [ ] Conozco el patrón Strangler Fig para migraciones
- [ ] Sé qué es "Database per Service" y por qué es una regla, no una sugerencia
- [ ] Sé qué hace un API Gateway (5 responsabilidades)
- [ ] Sé qué es Service Discovery y por qué en K8s a veces no hace falta Eureka
- [ ] Tengo una opinión madura sobre "cuándo NO usar microservicios"
- [ ] Puedo conectar esto con Saga, CQRS y Kafka (ya cubiertos en `01_ARQUITECTURA.md`)