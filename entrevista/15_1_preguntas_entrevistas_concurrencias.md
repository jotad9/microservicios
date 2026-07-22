# 🎤 Preguntas de Entrevista — Concurrencia en Java (con respuestas modelo)

> Este archivo son **preguntas reales de entrevistas técnicas** en banca.
> Para cada una doy una **respuesta modelo completa** con código.
> Úsalo como: intenta responder primero, luego compara con la respuesta.

---

## Pregunta 1 — El contador concurrente (la más básica)

**Entrevistador:**
> "Tengo un contador compartido entre 100 hilos. Cada hilo lo incrementa 10.000 veces. ¿Cuál será el valor final? ¿Qué puede salir mal?"

**Respuesta modelo:**

El valor **debería ser 1.000.000** (100 × 10.000), pero en la práctica saldrá algo como **987.342**.

**¿Por qué?** Porque `counter++` **no es atómico**. Son tres operaciones:
1. Lee el valor actual de `counter` desde memoria
2. Suma 1
3. Escribe el resultado de vuelta

Si dos hilos leen 5 a la vez, ambos suman 1 y escriben 6 → se pierde un incremento.

**Código del problema:**
```java
private int counter = 0;
public void increment() {
    counter++;   // ❌ race condition
}
```

**Código arreglado** (con `AtomicInteger`):
```java
private final AtomicInteger counter = new AtomicInteger(0);
public void increment() {
    counter.incrementAndGet();   // ✅ atómico a nivel CPU, sin locks
}
```

**Cómo lo haría en una entrevista:** "El problema es que `++` no es una única operación máquina. Usaría `AtomicInteger`, que implementa CAS (Compare-And-Swap) a nivel de CPU sin necesidad de bloqueos, muy eficiente. Si la sección crítica tuviera más lógica, usaría `synchronized` o `ReentrantLock`."

---

## Pregunta 2 — `volatile` vs `synchronized` (la trampa clásica)

**Entrevistador:**
> "¿Cuál es la diferencia entre `volatile` y `synchronized`? ¿Puedo usar `volatile` para un contador?"

**Respuesta modelo:**

| Aspecto | `volatile` | `synchronized` |
|---|---|---|
| **Visibilidad** | ✅ Sí — todos los hilos ven el último valor | ✅ Sí |
| **Atomicidad** | ❌ No — `count++` sigue siendo 3 ops | ✅ Sí — dentro del bloque es exclusivo |
| **Exclusión mutua** | ❌ No — múltiples hilos pueden acceder | ✅ Sí — un hilo a la vez |
| **Rendimiento** | Muy bajo (simple barrera de memoria) | Medio (lock de monitor del SO) |

**`volatile` está diseñado para FLAGS:**
```java
private volatile boolean running = true;

public void run() {
    while (running) {
        // ... trabajo ...
    }
}

public void stop() {
    running = false;   // el hilo del while lo ve al instante
}
```

**`volatile` NO es suficiente para contadores:**
```java
private volatile int count = 0;
count++;   // ❌ SIGUE SIENDO RACE CONDITION
           // volatile te da visibilidad, pero no protege la operación de 3 pasos
```

**La respuesta para el entrevistador:** "`volatile` garantiza visibilidad y prohíbe reordenación, pero no atomicidad. La úso para flags o banderas que un hilo escribe y otros leen. Para contadores o cualquier operación `read-modify-write`, necesito `AtomicInteger` o `synchronized`."

---

## Pregunta 3 — `ExecutorService` y `newFixedThreadPool` (peligro en prod)

**Entrevistador:**
> "Quiero procesar 10.000 peticiones en paralelo. Voy a usar `Executors.newFixedThreadPool(50)`. ¿Problema?"

**Respuesta modelo:**

**Sí, hay problema grave.** `newFixedThreadPool` usa una cola **ilimitada**. Si las peticiones llegan más rápido de lo que se procesan, la cola crece sin límite → **OutOfMemoryError**.

```java
// ❌ PELIGRO en prod:
ExecutorService executor = Executors.newFixedThreadPool(50);
// Internamente es:
// new ThreadPoolExecutor(50, 50, 60L, TimeUnit.SECONDS,
//                        new LinkedBlockingQueue<>());  ← ILIMITADA
```

**Arreglo correcto — define el pool a mano:**

```java
ThreadPoolExecutor executor = new ThreadPoolExecutor(
    20,                                              // corePoolSize: mín hilos
    50,                                              // maxPoolSize: máx hilos
    60L, TimeUnit.SECONDS,                           // keepAlive para hilos extra
    new ArrayBlockingQueue<>(5000),                  // cola ACOTADA (importante)
    new ThreadPoolExecutor.CallerRunsPolicy()        // qué hacer si se llena
);

// Procesar 10.000 tareas:
for (int i = 0; i < 10000; i++) {
    executor.submit(() -> processRequest());
        // Si se llena: CallerRunsPolicy hace que el hilo que envía la tarea
        // la procese él mismo → frena automáticamente
}
```

**Cómo funciona el flujo:**
1. **Tarea 1-20**: se crean 20 hilos (corePoolSize) y procesan directamente
2. **Tarea 21-5020**: entran en la cola (acotada a 5000)
3. **Tarea 5021-5050**: como la cola está llena y tenemos < 50 hilos, se crean más hilos
4. **Tarea 5051+**: cola llena + 50 hilos máximo → `CallerRunsPolicy` → el hilo que envía procesa la tarea

**La respuesta para el entrevistador:** "Nunca uso `newFixedThreadPool` en producción porque la cola es ilimitada. Defino un `ThreadPoolExecutor` con cola acotada y una `CallerRunsPolicy`, que hace de freno natural: cuando se satura, el hilo productor se ve obligado a procesar tareas él mismo, ralentizándose, y el sistema se autorregula en vez de reventar."

---

## Pregunta 4 — `wait()` / `notify()` (raras pero preguntan)

**Entrevistador:**
> "Escribe un ejemplo simple de un productor que llena una cola y un consumidor que la vacía, usando `wait` y `notify`."

**Respuesta modelo:**

```java
public class ProducerConsumer {
    private final Queue<Integer> queue = new LinkedList<>();
    private final int MAX_SIZE = 10;
    private final Object lock = new Object();

    // PRODUCTOR
    public void produce(int value) throws InterruptedException {
        synchronized (lock) {
            // Espera mientras la cola esté llena
            while (queue.size() == MAX_SIZE) {   // ⚠️ WHILE, no if (spurious wakeups)
                lock.wait();                    // libera el lock y duerme
            }
            queue.offer(value);
            System.out.println("Producido: " + value + ", tamaño: " + queue.size());
            lock.notifyAll();                   // despierta a los consumidores
        }
    }

    // CONSUMIDOR
    public int consume() throws InterruptedException {
        synchronized (lock) {
            // Espera mientras la cola esté vacía
            while (queue.isEmpty()) {           // ⚠️ WHILE, no if
                lock.wait();                    // libera el lock y duerme
            }
            int value = queue.poll();
            System.out.println("Consumido: " + value + ", tamaño: " + queue.size());
            lock.notifyAll();                   // despierta a los productores
            return value;
        }
    }

    // Test
    public static void main(String[] args) {
        ProducerConsumer pc = new ProducerConsumer();
        
        // Productor en hilo separado
        new Thread(() -> {
            try {
                for (int i = 0; i < 20; i++) {
                    pc.produce(i);
                    Thread.sleep(50);
                }
            } catch (InterruptedException e) {}
        }).start();

        // Consumidor en hilo separado
        new Thread(() -> {
            try {
                for (int i = 0; i < 20; i++) {
                    pc.consume();
                    Thread.sleep(100);
                }
            } catch (InterruptedException e) {}
        }).start();
    }
}
```

**Reglas de oro:**
1. **SIEMPRE dentro de `synchronized`** sobre el mismo objeto
2. **SIEMPRE en un `while`, nunca en `if`** (los despertares espurios son reales)
3. **`notifyAll()` > `notify()`** — notifica a todos, es más seguro

**En la práctica real:** no escribes esto a mano. Usas `BlockingQueue` que ya tiene todo incluido. Pero lo preguntan para ver fundamentos.

**La respuesta para el entrevistador:** "Las tres reglas que siempre sigo: `wait()` dentro de `synchronized`, siempre en un `while` por los despertares espurios, y `notifyAll()` para despertar a todos. En código real uso `BlockingQueue` que encapsula este patrón."

---

## Pregunta 5 — `CompletableFuture` y agregación

**Entrevistador:**
> "Necesito llamar a 5 servicios en paralelo (cuentas, préstamos, tarjetas, depósitos, inversiones) y combinar sus resultados. Escribe el código sin bloquear."

**Respuesta modelo:**

```java
@Service
public class PositionService {
    private final Executor executor;  // TU pool, no el commonPool
    private final AccountClient accountClient;
    private final LoansClient loansClient;
    private final CardsClient cardsClient;
    private final DepositsClient depositsClient;
    private final InvestmentsClient investmentsClient;

    public CompletableFuture<GlobalPosition> getPosition(String accountId) {
        // Lanzar las 5 llamadas en PARALELO (independientes)
        CompletableFuture<Account> accountF =
            CompletableFuture.supplyAsync(() -> accountClient.get(accountId), executor);
        
        CompletableFuture<List<Loan>> loansF =
            CompletableFuture.supplyAsync(() -> loansClient.findByAccount(accountId), executor);
        
        CompletableFuture<List<Card>> cardsF =
            CompletableFuture.supplyAsync(() -> cardsClient.findByAccount(accountId), executor);
        
        CompletableFuture<List<Deposit>> depositsF =
            CompletableFuture.supplyAsync(() -> depositsClient.findByAccount(accountId), executor);
        
        CompletableFuture<Portfolio> investmentsF =
            CompletableFuture.supplyAsync(() -> investmentsClient.get(accountId), executor);

        // Cuando TODOS terminen, combinar resultados
        return CompletableFuture.allOf(accountF, loansF, cardsF, depositsF, investmentsF)
            .thenApply(v -> {   // Todos terminaron, construir la posición
                return GlobalPosition.builder()
                    .account(accountF.join())          // .join() es seguro, ya terminó
                    .loans(loansF.join())
                    .cards(cardsF.join())
                    .deposits(depositsF.join())
                    .investments(investmentsF.join())
                    .build();
            })
            .exceptionally(ex -> {                      // Si algo falla
                log.error("Error getting position", ex);
                return GlobalPosition.unavailable();    // fallback
            });
    }
}

// Uso en el controlador (no bloquea, devuelve CompletableFuture)
@GetMapping("/v1/accounts/{id}/position")
public CompletableFuture<GlobalPosition> getPosition(@PathVariable String id) {
    return positionService.getPosition(id);
    // Spring convierte el CF en Mono → devuelve 200 cuando esté listo
}
```

**Explicación por pasos:**
- **`supplyAsync(..., executor)`**: lanza cada llamada en tu pool (no en el commonPool compartido)
- **`allOf(...)`**: crea un CF que se completa cuando TODOS los demás terminan
- **`thenApply(...)`**: cuando todos terminen, transforma el resultado combinando
- **`.join()`**: seguro aquí porque el CF ya terminó
- **`.exceptionally(...)`**: si alguno falla, usas un fallback

**Ventaja:** el tiempo total es el **máximo de los 5**, no la suma. Si cada llamada tarda 500ms, el total es ~500ms, no 2500ms.

**La respuesta para el entrevistador:** "Lanzo las 5 llamadas independientes con `supplyAsync` en mi propio executor para no contaminar el `commonPool`. Luego las combino con `allOf`, que espera a que todas terminen. La gran ventaja es que el tiempo total es el máximo de las 5, no la suma. Manejo errores con `exceptionally` para un fallback limpio."

---

## Pregunta 6 — Deadlock y cómo evitarlo

**Entrevistador:**
> "¿Cómo provocarías un deadlock? ¿Cómo lo evitas? ¿Cómo lo detectas en producción?"

**Respuesta modelo:**

### Cómo se produce un deadlock:

```java
// ❌ DEADLOCK SEGURO
public class BankTransfer {
    public void transfer(Account from, Account to, BigDecimal amount) {
        synchronized (from) {                     // Hilo A: lock en from
            Thread.sleep(100);                    // simula tiempo de BD
            synchronized (to) {                   // Hilo A: espera lock en to
                from.debit(amount);
                to.credit(amount);
            }
        }
    }
}

// Escenario de la muerte:
// Hilo 1: transfer(A, B)  → lock A, espera lock B
// Hilo 2: transfer(B, A)  → lock B, espera lock A
// → Los dos se esperan mutuamente ETERNAMENTE
```

### Solución 1 — Orden global de locks (la más simple):

```java
public void transfer(Account from, Account to, BigDecimal amount) {
    // Siempre bloquear en el MISMO ORDEN (por ID)
    Account first  = from.getId().compareTo(to.getId()) < 0 ? from : to;
    Account second = first == from ? to : from;
    
    synchronized (first) {
        synchronized (second) {
            if (first == from) {
                from.debit(amount); to.credit(amount);
            } else {
                from.credit(amount); to.debit(amount);
            }
        }
    }
}

// Ahora:
// Hilo 1: transfer(A, B)  → siempre bloquea A primero, luego B
// Hilo 2: transfer(B, A)  → siempre bloquea A primero, luego B
// → Sin deadlock, porque el orden es determinista
```

### Solución 2 — `tryLock` con timeout (rompe hold-and-wait):

```java
public boolean transfer(Account from, Account to, BigDecimal amount) throws InterruptedException {
    ReentrantLock lock1 = from.getLock();
    ReentrantLock lock2 = to.getLock();
    
    if (lock1.tryLock(1, TimeUnit.SECONDS)) {
        try {
            if (lock2.tryLock(1, TimeUnit.SECONDS)) {
                try {
                    from.debit(amount);
                    to.credit(amount);
                    return true;
                } finally {
                    lock2.unlock();
                }
            } else {
                // No conseguí lock2 → suelto lock1 y reintento
                log.warn("Timeout adquiriendo lock en {}", to.getId());
                return false;
            }
        } finally {
            lock1.unlock();
        }
    } else {
        log.warn("Timeout adquiriendo lock en {}", from.getId());
        return false;
    }
}

// Ahora no hay deadlock porque si no consigo ambos locks en 1s, suelto todo y reintento
```

### Cómo detectar un deadlock en producción:

```bash
# Generar thread dump (Spring Boot)
curl http://localhost:8080/actuator/threaddump

# O con jcmd
jcmd <PID> Thread.print

# O con jstack (la más clásica)
jstack <PID> | grep -A 30 "Found one Java-level deadlock"

# Salida típica:
# Found one Java-level deadlock:
# =============================
# "Thread-1":
#   waiting to lock monitor 0x00007f8b8d001370 (object at 0x00000000c0e1b000),
#   which is held by "Thread-2"
# "Thread-2":
#   waiting to lock monitor 0x00007f8b8d001400 (object at 0x00000000c0e1b050),
#   which is held by "Thread-1"
```

**La respuesta para el entrevistador:** "Para evitar deadlock, dos estrategias: establecer un orden global de adquisición de locks (siempre los cojo en el mismo orden, p.ej. por ID), o usar `ReentrantLock.tryLock(timeout)` que rompe la condición de 'hold-and-wait'. En producción, si un servicio se cuelga sin consumir CPU, mi primer movimiento es `jstack` para ver el thread dump y buscar 'Found one Java-level deadlock'."

---

## Pregunta 7 — `ThreadLocal` y la trampa del pool

**Entrevistador:**
> "Uso `ThreadLocal` para guardar el `userId` de la petición. ¿Hay algún riesgo? ¿Qué puede salir mal?"

**Respuesta modelo:**

**Sí, hay un riesgo crítico: fuga de datos entre peticiones.**

```java
// ❌ PELIGROSO en producción con pools
private static final ThreadLocal<String> userId = new ThreadLocal<>();

@GetMapping("/accounts")
public List<Account> getAccounts() {
    String id = userId.get();  // Debería ser el user de ESTA petición
    return accountService.findByUser(id);
}

// Escenario de desastre:
// 1. Petición A (usuario Juan): userId.set("juan")
// 2. Tomcat procesa A con hilo T1
// 3. T1 termina y se devuelve al pool
// 4. Petición B (usuario María): Tomcat reasigna el MISMO hilo T1
// 5. El código en B llama userId.get() → ¡DEVUELVE "juan" (del usuario anterior)!
// 6. María ve los datos de Juan → INCIDENTE DE SEGURIDAD
```

**Solución — limpiar SIEMPRE en un filtro:**

```java
@Component
public class SecurityContextFilter extends OncePerRequestFilter {
    private static final ThreadLocal<String> userId = new ThreadLocal<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String idToken = extractToken(request);
        String id = jwtService.extractUserId(idToken);
        
        userId.set(id);  // guarda para esta petición
        
        try {
            chain.doFilter(request, response);
        } finally {
            userId.remove();  // ⚠️ CRÍTICO: limpia antes de devolver el hilo al pool
        }
    }
    
    public static String getCurrentUserId() {
        return userId.get();
    }
}
```

**Alternativa moderna — `ScopedValue` (Java 21+):**

```java
// En Java 21, en lugar de ThreadLocal:
private static final ScopedValue<String> userId = ScopedValue.newInstance();

// Usage:
ScopedValue.where(userId, "juan").run(() -> {
    // userId está disponible solo dentro de este scope
    String id = userId.get();
});
// userId se limpia automáticamente al salir del scope
```

**Otra trampa — `ThreadLocal` con código asíncrono:**

```java
@Async
public CompletableFuture<Void> processPayment(Payment p) {
    String userId = SecurityContextFilter.getCurrentUserId();  // ❌ NULO
    // La ejecución saltó a otro hilo → el ThreadLocal no viajó
    return CompletableFuture.completedFuture(null);
}

// Solución: pasar explícitamente o usar Context de Reactor
```

**La respuesta para el entrevistador:** "Uso `ThreadLocal` para el usuario autenticado, pero SIEMPRE dentro de un filtro que hace `remove()` en un `finally`. Si no, al reutilizarse el hilo en el siguiente request, otro usuario ve los datos del anterior. Y con código asíncrono o `@Async`, el `ThreadLocal` no viaja porque salta de hilo, así que tengo cuidado o paso el contexto explícitamente. En Java 21 usaría `ScopedValue` que se limpia automáticamente."

---

## Pregunta 8 — Virtual Threads (Java 21+ — futuro, no en Java 18)

**Entrevistador:**
> "¿Conoces los virtual threads? ¿Cuándo los usarías en banca? ¿Hay alguna trampa?"

**Respuesta modelo (para Java 21+):**

> **En Java 18 aún NO existen.** Los virtual threads llegaron en Java 19 (preview) y se estabilizaron en Java 21. Si trabajas con Java 18, **salta esta pregunta y ve a la 9**. Si la entrevista es para Java 21+, sigue:

**Los virtual threads son hilos ligerísimos que la JVM gestiona internamente.** Puedes crear millones sin problema (cada uno cuesta solo unos bytes vs ~1MB de un hilo normal). El SO no los ve; es puro overhead de la JVM.

```java
// Con hilos normales (imposible):
// 1 millón de hilos = 1 TB de memoria
// Tomcat está limitado a ~200-400 hilos

// Con virtual threads:
try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
    for (int i = 0; i < 1_000_000; i++) {
        executor.submit(() -> {
            // Llamada HTTP/BD que "bloquea"
            var response = externalApiClient.call();  // se "congela" pero libera el hilo real
            return response;
        });
    }
}
// UN hilo virtual POR TAREA — el sueño imposible con hilos normales
```

**En Spring Boot 3.2+ (requiere Java 21+):**

```yaml
spring:
  threads:
    virtual:
      enabled: true
```

```java
@Async
public CompletableFuture<Void> sendEmail() {
    // Esta tarea se ejecuta en un virtual thread automáticamente
    return CompletableFuture.completedFuture(null);
}

// Tomcat usa virtual threads si están habilitados
```

**En Java 18:** esta opción no existe. Tienes que esperar a Java 21+ o usar WebFlux si necesitas escalabilidad.

**La gran ventaja:** escribes código **bloqueante normal** (mucho más legible que Reactor) pero con la escalabilidad de Webflux.

```java
// ❌ Código bloqueante horrible con hilos normales (solo 200 concurrentes):
@GetMapping("/position")
public GlobalPosition getPosition(String id) {
    Account acc = accountClient.get(id);      // bloquea
    List<Loans> loans = loansClient.get(id);  // bloquea
    return combine(acc, loans);
}

// ✅ Con virtual threads, lo MISMO es escalable (millones concurrentes):
@GetMapping("/position")
public GlobalPosition getPosition(String id) {
    Account acc = accountClient.get(id);      // "bloquea" pero es un vt
    List<Loans> loans = loansClient.get(id);  // "bloquea" pero es un vt
    return combine(acc, loans);               // código idéntico, escalabilidad total
}
```

**La trampa — Pinning:**

```java
// ❌ PINNING: un virtual thread se "clava" al hilo real, pierdes la ventaja
public void transfer() {
    synchronized (lock) {   // ← si cede el hilo aquí dentro de synchronized,
        account.debit();    //   queda "clavado" al hilo real ← malo
    }
}

// ✅ Mejor con ReentrantLock (se puede desmontar):
private final ReentrantLock lock = new ReentrantLock();
public void transfer() {
    lock.lock();
    try {
        account.debit();    // si cede aquí, se desmonta limpiamente
    } finally {
        lock.unlock();
    }
}
```

**La respuesta para el entrevistador (si la vacante es Java 21+):** "Los virtual threads son hilos ligerísimos gestionados por la JVM, no por el SO. Puedo crear millones sin reventar la máquina. En banca los uso activando `spring.threads.virtual.enabled=true` en Spring Boot 3.2+. La ventaja es que escribo código bloqueante normal —mucho más legible que Reactor— pero con la escalabilidad de la programación reactiva. El único cuidado es el 'pinning' con `synchronized`, donde conviene usar `ReentrantLock`."

**La respuesta para el entrevistador (si trabajas con Java 18):** "Los virtual threads llegaron en Java 21. En Java 18 uso pools de hilos tradicionales con `ThreadPoolExecutor` acotado, o WebFlux si necesito escalabilidad reactiva sin bloquear. Está en mi roadmap migrar a Java 21 cuando la empresa lo permita."

---

## Pregunta 9 — Colecciones concurrentes (trucos típicos)

**Entrevistador:**
> "Uso un `HashMap` compartido entre hilos para cachear datos. ¿Problema? ¿Cómo lo arreglé?"

**Respuesta modelo:**

**Sí, problema grave:** `HashMap` **no es thread-safe**. Con escrituras concurrentes puede corromperse o entrar en bucle infinito (Java 7) o perder datos (Java 8+).

```java
// ❌ PELIGRO
Map<String, Payment> cache = new HashMap<>();

// Hilo A y B escriben a la vez → corrupción
cache.put("key1", payment1);
cache.put("key2", payment2);
```

**Solución 1 — `ConcurrentHashMap`:**

```java
// ✅ CORRECTO
Map<String, Payment> cache = new ConcurrentHashMap<>();

// Bloquea por segmento/bucket, no todo el mapa
cache.put("key1", payment1);    // hilo A bloquea bucket 1
cache.put("key2", payment2);    // hilo B bloquea bucket 2 → paralelo, rápido
```

**Pero cuidado — check-then-act NO es atómico ni con `ConcurrentHashMap`:**

```java
// ❌ STILL BROKEN: race condition entre líneas 1 y 2
if (!cache.containsKey("userId_123")) {          // 1. pregunta
    cache.put("userId_123", expensiveLoad());    // 2. si dos hilos llegan aquí, cargan DOS VECES
}

// ✅ ATÓMICO
cache.putIfAbsent("userId_123", expensiveLoad());   // una sola llamada, garantizado

// O si el cálculo es costoso:
cache.computeIfAbsent("userId_123", key -> {
    return expensiveLoad(key);   // se ejecuta MAX una vez
});
```

**Otra colección útil — `CopyOnWriteArrayList`:**

```java
// Para listas con MUCHAS lecturas y pocas escrituras
List<Payment> payments = new CopyOnWriteArrayList<>();
// Las escrituras copian todo el array (costoso)
// pero las lecturas NO necesitan locks (rápidas)
payments.add(payment);   // copia el array, lento
for (Payment p : payments) { ... }  // fast, sin locks
```

**La respuesta para el entrevistador:** "Cambio de `HashMap` a `ConcurrentHashMap`, que bloquea a nivel de segmento en lugar de todo el mapa. Pero el check-then-act no es atómico ni con eso, así que uso `putIfAbsent` o `computeIfAbsent` para garantizar que el cálculo se hace una sola vez. Para listas con muchas lecturas, `CopyOnWriteArrayList` evita locks en lectura."

---

## Pregunta 10 — Starvation vs Deadlock vs Livelock

**Entrevistador:**
> "Explícame deadlock, livelock y starvation. ¿Son lo mismo? ¿Cuándo ocurre cada uno?"

**Respuesta modelo:**

**NO son lo mismo, aunque todos son problemas de concurrencia:**

| Problema | Qué pasa | Síntoma | Ejemplo |
|---|---|---|---|
| **Deadlock** | Dos+ hilos esperan mutuamente → bloqueados eternamente | Cero CPU, aplicación colgada | Transfer(A→B) en T1 y Transfer(B→A) en T2, locks circulares |
| **Livelock** | Dos+ hilos se ceden el paso una y otra vez, no avanzan | CPU al 100%, pero sin progreso | Dos personas en un pasillo se agachan ambas a la vez, infinito |
| **Starvation** | Un hilo nunca consigue CPU/lock porque otros lo acaparan | El hilo está listo pero nunca se ejecuta | Un hilo de baja prioridad y uno de alta prioridad sin fin → nunca corre el bajo |

**Deadlock (el más común):**
```java
synchronized (a) {
    synchronized (b) { ... }    // T1 tiene 'a', espera 'b'
}

// T2:
synchronized (b) {
    synchronized (a) { ... }    // T2 tiene 'b', espera 'a'
}
// → T1 y T2 se esperan mutuamente. Cero CPU. Jstack muestra "Found deadlock".
```

**Livelock (raro pero interesante):**
```java
public void transferWithRetry(Account from, Account to, BigDecimal amount) {
    while (true) {  // ← BUCLE INFINITO
        try {
            if (lockA.tryLock(100, MS)) {
                if (lockB.tryLock(100, MS)) {
                    transfer();
                    lockB.unlock();
                    lockA.unlock();
                    return;
                }
                lockA.unlock();   // cedo, pero...
            }
            // T1: intenté, me cedo, reintento
            // T2: intenté, me cedo, reintento
            // → Siempre se ceden al mismo tiempo → NUNCA avanzan
            // CPU al 100%, sin progreso
        } catch (InterruptedException) {}
    }
}

// Solución: jitter (aleatorio) en los retries
Thread.sleep(new Random().nextInt(100));
```

**Starvation:**
```java
ThreadPoolExecutor pool = new ThreadPoolExecutor(
    1,  // 1 hilo
    1,
    0, TimeUnit.SECONDS,
    new LinkedBlockingQueue<>());

// Tarea alta prioridad infinita
executor.submit(() -> { while(true) {} });

// Tarea baja prioridad
executor.submit(() -> { System.out.println("Nunca corre"); });

// El hilo único está ocupado forever → la segunda tarea NUNCA se ejecuta (starved)
```

**La respuesta para el entrevistador:** "Deadlock es cuando dos hilos se esperan mutuamente (síntoma: cero CPU, jstack muestra deadlock). Livelock es cuando se ceden el paso continuamente sin avanzar (síntoma: CPU alta, ningún progreso). Starvation es cuando un hilo nunca consigue CPU porque otros lo acaparan. Deadlock es el más grave y el que más veo."

---

## Pregunta bonus — Benchmark y decisión: ¿`AtomicInteger` o `synchronized`?

**Entrevistador:**
> "Tengo un contador de request que se actualizan constantemente. ¿Uso `AtomicInteger` o `synchronized`? ¿Por qué?"

**Respuesta modelo:**

**`AtomicInteger` por estos motivos:**

```java
// Benchmark real (1.000.000 incrementos, 1000 hilos):

AtomicInteger:      ~250ms   ← GANADOR
synchronized:       ~450ms
ReentrantLock:      ~480ms
LongAdder:          ~180ms   ← MEJOR si es solo conteos (no compareCAS)
```

**Razón técnica — CAS sin bloqueos vs locks:**

```
AtomicInteger.incrementAndGet():
  1. Lee value actual
  2. Calcula nuevo = actual + 1
  3. CAS(actual, nuevo)  ← operación atómica de CPU
     Si otro hilo cambió el valor → reintenta desde el paso 1
  → Sin bloqueos (lock-free), muy rápido

synchronized:
  1. Hilo intenta entrar al bloque
  2. Si hay otro → SE BLOQUEA y duerme (costoso, entra en kernel)
  3. Cuando el otro termina, lo despierta
  → Más costoso si hay contención
```

**Cuándo cada uno:**

- **`AtomicInteger`**: contador puro, mucha contención, máxima velocidad
- **`synchronized`**: cuando tienes VARIAS operaciones que van juntas (débito + crédito)
- **`LongAdder`**: contadores de métricas con MUCHÍSIMA contención (reparte el counting en buckets)

**Código para un contador de requests:**

```java
// ✅ Lo que usaría en banca para métricas
private final AtomicLong requestCount = new AtomicLong(0);
private final AtomicLong errorCount = new AtomicLong(0);

@GetMapping("/v1/payments")
public Payment process() {
    requestCount.incrementAndGet();
    try {
        // ...
        return payment;
    } catch (Exception ex) {
        errorCount.incrementAndGet();
        throw ex;
    }
}

// O si es una métrica ULTRA crítica de alto volumen:
private final LongAdder requestCount = new LongAdder();
requestCount.increment();
// Y luego:
long total = requestCount.sum();  // suma los contadores distribuidos
```

**La respuesta para el entrevistador:** "`AtomicInteger` para contadores puros porque usa CAS a nivel de CPU sin necesidad de bloqueos. Benchmarks muestran que es un 40-50% más rápido que `synchronized` en contención alta. Pero si tengo varias operaciones que deben ir juntas —como un débito y un crédito— uso `synchronized`. Y si es una métrica de muy alto volumen con tremenda contención, paso a `LongAdder` que distribuye el conteo."

---

## Meta — Cómo preparar las respuestas

**Estructura que funciona para TODAS:**
```
1. Entiendo el problema → explico en 1 frase qué puede fallar
2. Muestro código ROTO ("así falla")
3. Muestro código ARREGLADO ("así lo arreglo")
4. Explico por qué funciona (CAS / locks / visibilidad)
5. Cierro con una frase para decirle al entrevistador
```

**Trucos para no quedarte en blanco:**
- Si no sabes la respuesta → pregunta: "¿Es en el contexto de baja o alta contención?"
- Dibuja el estado de los hilos si puedes (pizarra virtual)
- Lleva el código a ejemplos que conoces (transferencias de dinero en banca = locks)
- Si pides permiso para escribir código, hazlo completo (incluyendo `finally`, `try-catch`, etc.)

**Palabras clave que demuestran nivel:**
- "race condition"
- "atomicidad"
- "visibilidad"
- "CAS (Compare-And-Swap)"
- "contención"
- "backpressure"
- "lock-free"
- "spurious wakeups"