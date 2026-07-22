# 🧵 Concurrencia e Hilos en Java — El bloque que más te van a apretar

> [← Volver al índice](./README.md)
>
> ⭐ **Si te preguntan mucho de hilos, este es tu archivo.** No te van a pedir que recites la API:
> te van a poner un escenario ("dos hilos tocan el mismo saldo", "el pool se satura") y quieren ver
> si entiendes *qué falla*, *por qué* y *cómo lo arreglas*. Aprende el porqué, no solo el qué.

---

## Glosario rápido

| Término | Qué es |
|---|---|
| **Proceso** | Programa en ejecución con su propia memoria aislada (tu JAR corriendo) |
| **Hilo (Thread)** | Unidad de ejecución *dentro* de un proceso. Comparte memoria (heap) con los demás hilos |
| **Race condition** | Dos hilos tocan el mismo dato sin coordinarse → el resultado depende del orden de ejecución |
| **Atomicidad** | La operación se ejecuta "de una pieza": o toda o nada, sin que otro hilo la interrumpa |
| **Visibilidad** | Que un cambio hecho por un hilo lo *vean* los demás (y no una copia cacheada en su CPU) |
| **Deadlock** | Dos hilos se bloquean mutuamente esperando un recurso que el otro tiene |
| **Monitor / lock** | El "candado" que garantiza que solo un hilo entra en una sección crítica |
| **JMM** | Java Memory Model — las reglas de qué ve cada hilo y en qué orden |
| **CAS** | Compare-And-Swap — operación atómica de CPU en la que se basan las clases `Atomic` |

---

## 1️⃣ Los 3 problemas que causa la concurrencia (memorízalos)

Todo problema de hilos es una de estas tres cosas. Si sabes clasificarlo, sabes resolverlo.

```
1. VISIBILIDAD   → un hilo cambia una variable, otro sigue viendo el valor viejo
                   (cada CPU cachea variables en sus registros / L1)
                   Solución: volatile, synchronized, Atomic

2. ATOMICIDAD    → count++ NO es una operación, son TRES (leer, sumar, escribir)
                   Dos hilos se pisan en medio → se pierde un incremento
                   Solución: synchronized, AtomicInteger, Lock

3. ORDENACIÓN    → el compilador/CPU reordena instrucciones para optimizar
                   (reordering) → otro hilo ve los cambios en orden inesperado
                   Solución: volatile (barrera de memoria), synchronized
```
**El ejemplo canónico — el contador roto y arreglado:**

### ❌ Sin protección (la carrera):

```java
private int counter = 0;
 
public void increment() {
    counter++;   // ❌ NO atómico: 1) lee counter  2) suma 1  3) escribe counter
}
 
// Escenario de desastre:
public static void main(String[] args) throws InterruptedException {
    BrokenCounter broken = new BrokenCounter();
    List<Thread> threads = new ArrayList<>();
    for (int i = 0; i < 1000; i++) {
        threads.add(new Thread(() -> {
            for (int j = 0; j < 1000; j++) {
                broken.increment();
            }
        }));
    }
    threads.forEach(Thread::start);
    threads.forEach(t -> {
        try { t.join(); } catch (InterruptedException e) {}
    });
    System.out.println("Esperado: 1.000.000, Real: " + broken.counter);
    // Salida típica: Esperado: 1.000.000, Real: 987342 ← se pierden incrementos
}
```

**¿Qué pasa en microsegundos?**
```
Hilo A: lee counter=5
         ↓
Hilo B: lee counter=5 (aún no escribió A)
         ↓
Hilo A: suma 1 → 6, ESCRIBE
         ↓
Hilo B: suma 1 → 6, ESCRIBE ← SOBRESCRIBE los cambios de A
         
Resultado: counter=6, pero debería ser 7 (se perdió un incremento)
```
 
---

### ✅ Solución 1 — `AtomicInteger` (la moderna, sin locks, mejor para contadores puros)

```java
private final AtomicInteger counter = new AtomicInteger(0);
 
public void increment() {
    counter.incrementAndGet();   // ✅ atómico, usa CAS a nivel CPU, sin bloqueos
}
 
// Test:
public static void main(String[] args) throws InterruptedException {
    AtomicCounter atomic = new AtomicCounter();
    List<Thread> threads = new ArrayList<>();
    for (int i = 0; i < 1000; i++) {
        threads.add(new Thread(() -> {
            for (int j = 0; j < 1000; j++) {
                atomic.increment();
            }
        }));
    }
    threads.forEach(Thread::start);
    threads.forEach(t -> {
        try { t.join(); } catch (InterruptedException e) {}
    });
    System.out.println("Resultado: " + atomic.counter.get());  // Siempre 1.000.000 ✅
}
```

**Otros métodos útiles de `AtomicInteger`:**
```java
counter.getAndIncrement();           // devuelve el valor VIEJO, luego incrementa
counter.addAndGet(5);                // suma 5 de forma atómica
counter.compareAndSet(10, 0);        // CAS: pon 0 solo si el valor es 10
counter.decrementAndGet();           // decrementa de forma atómica
```
 
---

### ✅ Solución 2 — `synchronized` (cuando hay VARIAS operaciones en la sección crítica)

```java
private int counter = 0;
private final Object lock = new Object();
 
public void increment() {
    synchronized (lock) {           // ✅ solo un hilo a la vez dentro del bloque
        counter++;
    }
}
 
// Si tienes MÁS lógica en la sección crítica:
public void transferAndIncrement(Account from, Account to, BigDecimal amount) {
    synchronized (lock) {
        from.debit(amount);          // ambas operaciones son atómicas juntas
        to.credit(amount);
        counter++;                   // y el contador se actualiza con todo lo demás
    }
}
 
// Test:
public static void main(String[] args) throws InterruptedException {
    SynchronizedCounter sync = new SynchronizedCounter();
    List<Thread> threads = new ArrayList<>();
    for (int i = 0; i < 1000; i++) {
        threads.add(new Thread(() -> {
            for (int j = 0; j < 1000; j++) {
                sync.increment();
            }
        }));
    }
    threads.forEach(Thread::start);
    threads.forEach(t -> {
        try { t.join(); } catch (InterruptedException e) {}
    });
    System.out.println("Resultado: " + sync.counter);  // Siempre 1.000.000 ✅
}
```
 
---

### ✅ Solución 3 — `ReentrantLock` (cuando necesitas `tryLock` o lógica compleja)

```java
private int counter = 0;
private final ReentrantLock lock = new ReentrantLock();
 
public void increment() {
    lock.lock();
    try {
        counter++;
    } finally {
        lock.unlock();   // ⚠️ SIEMPRE en finally
    }
}
 
// Con timeout — no te quedas bloqueado ETERNAMENTE
public boolean incrementWithTimeout() {
    try {
        if (lock.tryLock(2, TimeUnit.SECONDS)) {   // intenta adquirir, espera max 2s
            try {
                counter++;
                return true;
            } finally {
                lock.unlock();
            }
        } else {
            log.warn("No conseguí el lock en 2 segundos, el sistema está saturado");
            return false;
        }
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
    }
}
 
// Test:
public static void main(String[] args) throws InterruptedException {
    ReentrantLockCounter reentrant = new ReentrantLockCounter();
    List<Thread> threads = new ArrayList<>();
    for (int i = 0; i < 1000; i++) {
        threads.add(new Thread(() -> {
            for (int j = 0; j < 1000; j++) {
                reentrant.increment();
            }
        }));
    }
    threads.forEach(Thread::start);
    threads.forEach(t -> {
        try { t.join(); } catch (InterruptedException e) {}
    });
    System.out.println("Resultado: " + reentrant.counter);  // Siempre 1.000.000 ✅
}
```
 
---

## 2️⃣ Ciclo de vida de un hilo

```
      start()                    scheduler lo elige
NEW ──────────► RUNNABLE ◄──────────────────────► RUNNING (ejecutándose)
                   ▲                                  │
                   │                                  │ wait() / sleep() / join() /
                   │  notify() / fin del sleep /       │ esperar un lock
                   │  lock disponible                  ▼
                   └──────────────────────── BLOCKED / WAITING / TIMED_WAITING
                                                       │
                                                  run() termina
                                                       ▼
                                                  TERMINATED
```

| Estado | Cuándo |
|---|---|
| `NEW` | Creado con `new Thread()` pero aún sin `start()` |
| `RUNNABLE` | Listo para ejecutar (puede estar corriendo o esperando CPU) |
| `BLOCKED` | Esperando entrar en un bloque `synchronized` (otro hilo tiene el lock) |
| `WAITING` | `wait()`, `join()` sin timeout — espera indefinida hasta que lo despierten |
| `TIMED_WAITING` | `sleep(ms)`, `wait(ms)` — espera con tope de tiempo |
| `TERMINATED` | El método `run()` terminó (normal o por excepción) |

**Trampa clásica:** `Thread.sleep()` **NO libera el lock**; `Object.wait()` **SÍ lo libera**. Por eso `wait/notify` van siempre dentro de un `synchronized`.

---

---

## 3️⃣ `Runnable` vs `Callable` — la base de todo

### La diferencia básica

```java
// ── Runnable ──────────────────────────────────────────
// NO devuelve nada (void), NO puede lanzar checked exceptions
Runnable task = () -> {
    log.info("Procesando...");
    // No devuelve nada
};
 
// ── Callable ──────────────────────────────────────────
// SÍ devuelve un valor (tipo genérico <T>), SÍ puede lanzar checked exceptions
Callable<BigDecimal> task = () -> {
    // Calcula y DEVUELVE un valor
    return paymentService.calculateFee(payment);
};
 
Callable<String> stringTask = () -> {
    // Puede lanzar checked exceptions
    Thread.sleep(1000);  // throws InterruptedException
    return "Resultado";
};
```

### Ejecución a través de ExecutorService

```java
ExecutorService executor = new ThreadPoolExecutor(
    10, 50, 60, TimeUnit.SECONDS,
    new ArrayBlockingQueue<>(500),
    new ThreadPoolExecutor.CallerRunsPolicy());
 
// ── Con Runnable ──────────────────────────────────────
Runnable runnable = () -> log.info("No tengo resultado");
executor.execute(runnable);           // ← execute() para Runnable
executor.submit(runnable);             // ← también funciona submit()
 
// ── Con Callable ──────────────────────────────────────
Callable<BigDecimal> callable = () -> paymentService.calculateFee(payment);
Future<BigDecimal> future = executor.submit(callable);   // ← submit() para Callable
BigDecimal fee = future.get();                           // ← bloquea hasta tener resultado
```
 
---

## 🎯 ¿Qué es un `Future`?

**Un `Future` es un "boleto para el futuro".** Es un objeto que representa el resultado de una operación que está sucediendo en otro hilo, pero aún no está lista.

```
┌─────────────────────────────────────────────────────────┐
│ Tu hilo principal                                       │
├─────────────────────────────────────────────────────────┤
│                                                         │
│  Future<BigDecimal> future = executor.submit(task)     │
│  ↓ (obtienes el Future INMEDIATAMENTE, sin esperar)    │
│  ┌──────────────────────────────────────┐              │
│  │ Future: "el resultado estará pronto" │              │
│  └──────────────────────────────────────┘              │
│  ↓                                                      │
│  BigDecimal fee = future.get()  ← AQUÍ esperas        │
│                                                         │
└─────────────────────────────────────────────────────────┘
           ↓ En el thread pool
┌─────────────────────────────────────────────────────────┐
│ Hilo del executor (ejecutando la tarea)                │
├─────────────────────────────────────────────────────────┤
│                                                         │
│  paymentService.calculateFee(payment)  ← se ejecuta    │
│  (esto tarda 5 segundos)                               │
│  ↓ (termina)                                           │
│  Future marca el resultado como "LISTO"                │
│  future.get() en el hilo principal despierta           │
│                                                         │
└─────────────────────────────────────────────────────────┘
```
 
---

## 📋 Los métodos del `Future`

```java
Future<BigDecimal> future = executor.submit(callable);
 
// 1. get() — BLOQUEA hasta obtener el resultado
BigDecimal result = future.get();           // espera indefinidamente
BigDecimal result = future.get(5, TimeUnit.SECONDS);  // espera máximo 5s
 
// 2. isDone() — comprueba si ya terminó (SIN bloquear)
if (future.isDone()) {
    BigDecimal result = future.get();  // no bloqueará, está listo
}
 
// 3. isCancelled() — comprueba si se canceló
if (future.isCancelled()) {
    log.warn("La tarea fue cancelada");
}
 
// 4. cancel(boolean) — intenta cancelar la tarea
boolean wasCancelled = future.cancel(true);  // true = interrumpir si está corriendo
```
 
---

## 💡 Ejemplo real — Validación de pago (3 validadores en paralelo)

**Escenario:** Un pago necesita 3 validaciones:
1. Validar saldo
2. Validar límite diario
3. Validar si es fraude
   Sin paralelismo: 3 segundos (1 + 1 + 1)  
   Con paralelismo: 1 segundo (máximo de los 3, ejecutados en paralelo)

### ❌ SIN Future (bloqueante, lento)

```java
@Service
public class PaymentValidationBad {
    
    public PaymentValidationResult validate(Payment payment) {
        // Cada validación se hace SECUENCIAL
        
        BalanceResult balance = balanceValidator.validate(payment);  // 1s
        if (!balance.isValid()) return fail("Balance invalid");
        
        LimitResult limit = limitValidator.validate(payment);       // 1s
        if (!limit.isValid()) return fail("Limit exceeded");
        
        FraudResult fraud = fraudValidator.validate(payment);       // 1s
        if (!fraud.isValid()) return fail("Fraud detected");
        
        // Total: 3 segundos
        return success("Payment validated");
    }
}
```

### ✅ CON Future (paralelo, rápido)

```java
@Service
public class PaymentValidationGood {
    
    private final ExecutorService executor = new ThreadPoolExecutor(
        5, 10, 60, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(100),
        new ThreadPoolExecutor.CallerRunsPolicy());
    
    public PaymentValidationResult validate(Payment payment) {
        // Lanzar las 3 validaciones EN PARALELO
        Future<BalanceResult> balanceFuture = 
            executor.submit(() -> balanceValidator.validate(payment));
        
        Future<LimitResult> limitFuture = 
            executor.submit(() -> limitValidator.validate(payment));
        
        Future<FraudResult> fraudFuture = 
            executor.submit(() -> fraudValidator.validate(payment));
        
        try {
            // Esperar a que las 3 terminen (máximo 5 segundos total)
            BalanceResult balance = balanceFuture.get(5, TimeUnit.SECONDS);
            LimitResult limit = limitFuture.get(5, TimeUnit.SECONDS);
            FraudResult fraud = fraudFuture.get(5, TimeUnit.SECONDS);
            
            // Comprobar resultados
            if (!balance.isValid()) return fail("Balance invalid");
            if (!limit.isValid()) return fail("Limit exceeded");
            if (!fraud.isValid()) return fail("Fraud detected");
            
            // Total: ~1 segundo (tiempo del más lento de los 3)
            return success("Payment validated");
            
        } catch (TimeoutException e) {
            // Una o más validaciones tardaron más de 5 segundos
            log.error("Validation timeout: {}", e.getMessage());
            
            // IMPORTANTE: cancelar las tareas que aún corren
            balanceFuture.cancel(true);
            limitFuture.cancel(true);
            fraudFuture.cancel(true);
            
            return fail("Validation timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fail("Validation interrupted");
        }
    }
}
```
 
---

## 🚨 Las trampas del `Future`

### TRAMPA 1: Olvidar hacer `get()` (sin esperar el resultado)

```java
// ❌ PROBLEMA: lanzo la tarea pero NUNCA espero el resultado
Future<BigDecimal> future = executor.submit(callable);
return "Pago procesado";  // ← ¡¡ mentira, aún no terminó !!
 
// Si hay excepción en el hilo del executor, NUNCA lo sabes
 
// ✅ CORRECTO: siempre hacer get()
BigDecimal result = future.get();
return "Pago procesado: " + result;
```

### TRAMPA 2: No manejar TimeoutException

```java
// ❌ PROBLEMA: si tarda más de 10s, el usuario espera colgado
try {
    BigDecimal result = future.get(10, TimeUnit.SECONDS);
} catch (TimeoutException e) {
    // ¿Qué hago aquí? El usuario ya llevaba 10 segundos esperando...
    // Y la tarea sigue corriendo en el pool (desperdiciando recursos)
}
 
// ✅ CORRECTO: cancelar si tarda demasiado
try {
    BigDecimal result = future.get(2, TimeUnit.SECONDS);
} catch (TimeoutException e) {
    log.error("Validation too slow, cancelling");
    future.cancel(true);  // ← interrumpe la tarea
    return fail("Validation timeout");
}
```

### TRAMPA 3: No procesar excepciones del Future

```java
// ❌ PROBLEMA: excepción en el hilo del executor se pierde silenciosamente
try {
    BigDecimal result = future.get();
} catch (ExecutionException e) {
    // La causa real está envuelta aquí
    log.error("Error: {}", e.getMessage());  // "Task failed" (genérico)
    // Pero no sabes cuál fue el error real
}
 
// ✅ CORRECTO: inspeccionar la causa
try {
    BigDecimal result = future.get();
} catch (ExecutionException e) {
    Throwable cause = e.getCause();  // la excepción REAL del hilo
    if (cause instanceof InsufficientFundsException) {
        return fail("Saldo insuficiente");
    } else if (cause instanceof FraudDetectedException) {
        return fail("Transacción bloqueada por fraude");
    } else {
        log.error("Unexpected error: {}", cause.getMessage(), cause);
        return fail("Error procesando pago");
    }
}
```

### TRAMPA 4: Timeout en cada Future (acumula tiempo)

```java
// ❌ PROBLEMA: esperas 5s en cada uno, total 15s si fallan todos
try {
    BalanceResult balance = balanceFuture.get(5, SECONDS);     // 5s
    LimitResult limit = limitFuture.get(5, SECONDS);           // + 5s
    FraudResult fraud = fraudFuture.get(5, SECONDS);           // + 5s
} catch (TimeoutException e) { ... }
// Si los 3 fallan: 15 segundos de espera
 
// ✅ CORRECTO: usa un tiempo límite TOTAL
long deadline = System.currentTimeMillis() + 5000;  // 5s total
BalanceResult balance = balanceFuture.get(
    deadline - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
```
 
---

## 🏆 Resumen

> Regla de oro: en un servicio real **nunca** crees hilos con `new Thread().start()`.
> Usas un `ExecutorService` (pool) para controlar cuántos hilos hay y no reventar la máquina.

| Punto clave |
|---|
| **Runnable** = sin resultado, úsalo para tareas que solo hacen efectos secundarios |
| **Callable** = con resultado, úsalo para tareas que calculan algo |
| **Future** = "boleto al futuro", obtienes inmediatamente pero esperas en `.get()` |
| **Maneja `TimeoutException`** para no dejar usuarios colgados |
| **Cancela con `future.cancel(true)`** si se agota el timeout |
| **Atrapa `ExecutionException`** para saber qué falló en el otro hilo |
 
---

## 4️⃣ `synchronized`, `volatile`, `Atomic` — cuándo cada uno

Esta es la pregunta de concurrencia **número uno**. Ten clarísima la diferencia.

```java
// ── volatile ──────────────────────────────────────────────
// Garantiza VISIBILIDAD y prohíbe REORDENACIÓN. NO garantiza atomicidad.
// Úsalo para FLAGS booleanos que un hilo escribe y otros leen.
private volatile boolean running = true;

public void stop()  { running = false; }         // el hilo trabajador lo ve al instante
public void work()  { while (running) { ... } }  // sin volatile podría no verlo NUNCA

// volatile NO sirve para contadores:
private volatile int count = 0;
count++;   // ❌ sigue siendo race condition (visibilidad OK, atomicidad NO)


// ── synchronized ──────────────────────────────────────────
// Garantiza EXCLUSIÓN MUTUA (un hilo a la vez) + visibilidad.
// Úsalo cuando la sección crítica tiene VARIAS operaciones que deben ir juntas.
public synchronized void transfer(Account from, Account to, BigDecimal amount) {
    from.debit(amount);   // estas dos líneas deben ejecutarse
    to.credit(amount);    // sin que otro hilo se meta en medio
}
// También como bloque, para reducir el alcance del lock:
private final Object lock = new Object();
public void update() {
    // ... trabajo sin lock ...
    synchronized (lock) {   // solo bloquea lo imprescindible
        sharedState.mutate();
    }
}


// ── Atomic ────────────────────────────────────────────────
// Contadores/acumuladores concurrentes SIN locks. Usa CAS (Compare-And-Swap).
// Más rápido que synchronized para operaciones simples.
private final AtomicInteger processed = new AtomicInteger(0);
processed.incrementAndGet();                    // atómico y thread-safe
processed.addAndGet(5);
processed.compareAndSet(10, 0);                 // pon 0 solo si vale 10

// Para muchísima contención (métricas de alto volumen): LongAdder es aún mejor
private final LongAdder requestCount = new LongAdder();
requestCount.increment();   // reparte el conteo en celdas → menos contención que AtomicLong
```

| Herramienta | Visibilidad | Atomicidad | Exclusión mutua | Coste |
|---|:---:|:---:|:---:|---|
| `volatile` | ✅ | ❌ | ❌ | Muy bajo |
| `AtomicInteger` | ✅ | ✅ (op. simple) | ❌ (no bloquea) | Bajo (CAS) |
| `synchronized` | ✅ | ✅ | ✅ | Medio (lock) |
| `ReentrantLock` | ✅ | ✅ | ✅ + features | Medio |

> 💬 **Para el entrevistador:** *"`volatile` es solo visibilidad, para flags. Para un contador uso `AtomicInteger` porque `count++` no es atómico. Y cuando la sección crítica tiene varias operaciones que deben ir juntas —como un débito y un crédito— uso `synchronized` o un `ReentrantLock`."*

### Qué es CAS (por si insisten)

```
Compare-And-Swap: instrucción atómica de CPU.
  "Si el valor en memoria es EXPECTED, cámbialo por NEW. Si no, no hagas nada y avísame."

AtomicInteger.incrementAndGet() en bucle:
  1. lee valor actual (v = 5)
  2. calcula nuevo (n = 6)
  3. CAS(5, 6): ¿sigue siendo 5? → sí → escribe 6 ✅
                                 → no (otro hilo lo cambió) → reintenta desde el paso 1

Ventaja: sin bloqueo (lock-free) → no hay hilos dormidos esperando.
Riesgo:  con muchísima contención, muchos reintentos → ahí gana LongAdder.
```

---

## 5️⃣ `ExecutorService` y `ThreadPoolExecutor` — LA pregunta de nivel mid/senior

**Por qué existe:** crear un hilo cuesta ~1MB de stack y tiempo de SO. Con 10.000 peticiones no puedes crear 10.000 hilos → se agota la memoria. Un **pool** reutiliza un número fijo de hilos.

```java
// ❌ Los Executors.newXxx() de fábrica son cómodos pero PELIGROSOS en prod:
Executors.newFixedThreadPool(10);   // cola ILIMITADA → si entran tareas más rápido de
                                     // lo que salen, la cola crece hasta OutOfMemoryError
Executors.newCachedThreadPool();    // hilos ILIMITADOS → puede crear miles → OOM

// ✅ En producción define el pool a mano y controla TODO:
ThreadPoolExecutor executor = new ThreadPoolExecutor(
    10,                                  // corePoolSize: hilos que siempre viven
    50,                                  // maximumPoolSize: tope de hilos
    60L, TimeUnit.SECONDS,               // keepAlive: hilos extra ociosos mueren tras 60s
    new ArrayBlockingQueue<>(200),       // cola ACOTADA (no ilimitada) → 200 tareas en espera
    new ThreadFactoryBuilder().setNameFormat("payment-%d").build(),  // nombres = logs legibles
    new ThreadPoolExecutor.CallerRunsPolicy()   // qué hacer si se llena → ver abajo
);
```

### ⚠️ Cómo funciona el pool (esto lo preguntan seguro)

```
Llega una tarea:
  1. ¿Hay menos hilos que corePoolSize?      → crea un hilo nuevo y ejecuta
  2. ¿corePoolSize lleno?                     → mete la tarea en la COLA
  3. ¿Cola llena Y hilos < maximumPoolSize?   → crea hilo extra (hasta el máximo)
  4. ¿Cola llena Y máximo alcanzado?          → aplica la RejectedExecutionHandler
```

**Trampa mortal:** con `LinkedBlockingQueue` sin límite (la que usa `newFixedThreadPool`), el paso 2 nunca se llena → **el paso 3 nunca ocurre** → `maximumPoolSize` es decorativo. Por eso se usa cola acotada.

### Políticas de rechazo (`RejectedExecutionHandler`)

| Política | Qué hace |
|---|---|
| `AbortPolicy` (default) | Lanza `RejectedExecutionException` |
| `CallerRunsPolicy` | Ejecuta la tarea en el hilo que la envió → **hace de freno natural (backpressure)** |
| `DiscardPolicy` | Descarta la tarea en silencio (peligroso: pierdes trabajo) |
| `DiscardOldestPolicy` | Tira la más vieja de la cola y mete la nueva |

> `CallerRunsPolicy` es la favorita en sistemas serios: cuando el pool se satura, el propio hilo que produce tareas se pone a ejecutarlas → deja de producir tan rápido → el sistema se autorregula en vez de explotar.

### Cómo dimensionar el pool

```
Tareas CPU-bound (cálculo puro):  nº hilos ≈ nº núcleos  (o núcleos + 1)
Tareas I/O-bound (BD, HTTP):      nº hilos ≈ núcleos × (1 + tiempo_espera / tiempo_cpu)
                                  → muchos más hilos, porque pasan el rato esperando
```

> 💬 **Para el entrevistador:** *"Nunca uso `Executors.newFixedThreadPool` en prod porque su cola es ilimitada y puede tumbar la JVM con un OOM. Defino un `ThreadPoolExecutor` con cola acotada y una `CallerRunsPolicy` para tener backpressure. El tamaño depende de si la carga es CPU-bound —cerca del número de núcleos— o I/O-bound, donde subo bastante los hilos porque están esperando I/O."*

---

## 6️⃣ `CompletableFuture` — asincronía moderna (muy preguntada)

Un `Future` normal solo te deja hacer `.get()` (bloquea). `CompletableFuture` te deja **encadenar** y **combinar** sin bloquear. Es lo que hay detrás del ejemplo de "posición global" en banca.

```java
// Lanzar tarea async (usa ForkJoinPool.commonPool por defecto — OJO, ver aviso abajo)
CompletableFuture<Account> accountF =
    CompletableFuture.supplyAsync(() -> accountClient.get(id), myExecutor);

// thenApply  → transformar el resultado (función SÍNCRONA, devuelve un valor)
CompletableFuture<BigDecimal> balanceF = accountF.thenApply(Account::getBalance);

// thenCompose → encadenar OTRA llamada async (flatMap: la función devuelve un Future)
CompletableFuture<Statement> stmtF =
    accountF.thenCompose(acc -> statementClient.getStatement(acc.getId()));

// thenCombine → combinar DOS futures independientes cuando ambos terminen
CompletableFuture<Position> posF = balanceF.thenCombine(loansF,
    (balance, loans) -> new Position(balance, loans));

// allOf → esperar a que TODOS terminen (agregación en paralelo)
CompletableFuture<Void> all = CompletableFuture.allOf(accountF, loansF, cardsF);

// Manejo de errores
accountF
    .exceptionally(ex -> Account.unavailable())        // fallback ante excepción
    .handle((result, ex) -> ex != null ? fallback : result)  // maneja éxito Y error
    .whenComplete((result, ex) -> log.info("Terminado"));    // callback sin alterar el valor
```

**`thenApply` vs `thenCompose` (pregunta trampa):**
```
thenApply(fn)    → fn devuelve un VALOR normal         → CompletableFuture<T>
thenCompose(fn)  → fn devuelve OTRO CompletableFuture  → aplana el anidamiento
                   (es el flatMap: evita CompletableFuture<CompletableFuture<T>>)
```

> ⚠️ **Aviso serio:** `supplyAsync` sin executor usa el `ForkJoinPool.commonPool`, que es **compartido por toda la JVM** y está dimensionado para trabajo CPU, no para I/O bloqueante. Si haces llamadas HTTP/BD en él, agotas el pool común y afectas a todo. **Pásale siempre tu propio `Executor`** para tareas de I/O.

---

## 7️⃣ Colecciones concurrentes

```java
// ❌ HashMap NO es thread-safe: con escrituras concurrentes puede corromperse
//    (en Java 7 podía entrar en bucle infinito; en 8+ pierde datos)
Map<String, Payment> bad = new HashMap<>();

// ✅ ConcurrentHashMap: seguro y con alta concurrencia (bloqueo por bucket + CAS)
Map<String, Payment> good = new ConcurrentHashMap<>();

// ⚠️ El check-then-act NO es atómico ni con ConcurrentHashMap:
if (!map.containsKey(k)) { map.put(k, v); }   // ❌ dos hilos pueden pasar el if a la vez
// ✅ usa los métodos atómicos que ofrece:
map.putIfAbsent(k, v);
map.computeIfAbsent(k, key -> expensiveLoad(key));   // carga una sola vez, atómico
map.merge(k, 1, Integer::sum);                        // acumular contadores por clave
```

| Necesidad | Usa |
|---|---|
| Mapa concurrente | `ConcurrentHashMap` |
| Lista con muchas lecturas y pocas escrituras | `CopyOnWriteArrayList` (copia al escribir) |
| Cola productor-consumidor | `BlockingQueue` (`ArrayBlockingQueue`, `LinkedBlockingQueue`) |
| Cola con prioridad concurrente | `PriorityBlockingQueue` |

> `Collections.synchronizedMap` y `Hashtable` funcionan pero bloquean **todo el mapa** en cada operación → mucho peor rendimiento que `ConcurrentHashMap`, que bloquea a nivel de segmento/bucket.

### Patrón productor-consumidor con `BlockingQueue`

```java
BlockingQueue<Payment> queue = new LinkedBlockingQueue<>(1000);

// Productor: put() BLOQUEA si la cola está llena → backpressure automático
queue.put(payment);

// Consumidor: take() BLOQUEA si la cola está vacía → no hace busy-waiting
Payment p = queue.take();
```
> La `BlockingQueue` te ahorra escribir `wait/notify` a mano. Es la base de los `ThreadPoolExecutor`.

---

## 8️⃣ Locks explícitos — `ReentrantLock` y compañía

`synchronized` es simple pero rígido. `ReentrantLock` da control fino.

```java
private final ReentrantLock lock = new ReentrantLock();

public void process() {
    lock.lock();
    try {
        // sección crítica
    } finally {
        lock.unlock();   // ⚠️ SIEMPRE en finally, o dejas el lock bloqueado para siempre
    }
}

// La gran ventaja: tryLock con timeout → NO te quedas bloqueado indefinidamente
if (lock.tryLock(2, TimeUnit.SECONDS)) {
    try { ... } finally { lock.unlock(); }
} else {
    // no conseguí el lock en 2s → hago otra cosa en vez de esperar eternamente
}
```

| | `synchronized` | `ReentrantLock` |
|---|---|---|
| Liberación | Automática al salir del bloque | Manual (`unlock()` en `finally`) |
| `tryLock` con timeout | ❌ | ✅ (evita esperas eternas) |
| Interrumpible | ❌ | ✅ (`lockInterruptibly`) |
| Fairness (orden FIFO) | ❌ | ✅ (opcional) |
| Varias condiciones | ❌ (un solo wait-set) | ✅ (`newCondition()`) |

**`ReadWriteLock`** — cuando lees mucho y escribes poco: varios hilos leen a la vez, pero escribir es exclusivo.
```java
ReadWriteLock rw = new ReentrantReadWriteLock();
rw.readLock().lock();    // muchos lectores simultáneos
rw.writeLock().lock();   // un escritor, en exclusiva total
```

---

## 9️⃣ Sincronizadores — `CountDownLatch`, `Semaphore`, `CyclicBarrier`

```java
// ── CountDownLatch: "espera a que N tareas terminen" (una sola vez) ──
CountDownLatch latch = new CountDownLatch(3);
executor.submit(() -> { validateFraud(p);  latch.countDown(); });
executor.submit(() -> { checkBalance(p);   latch.countDown(); });
executor.submit(() -> { checkAml(p);       latch.countDown(); });
latch.await();   // el hilo principal espera aquí hasta que los 3 hagan countDown()
// Ahora sé que las 3 validaciones terminaron → sigo


// ── Semaphore: limita cuántos hilos acceden a la vez (rate limit / pool de recursos) ──
Semaphore semaphore = new Semaphore(5);   // máximo 5 llamadas simultáneas al banco externo
semaphore.acquire();
try { externalBankClient.call(); } finally { semaphore.release(); }
// Es la idea que hay detrás del Bulkhead de Resilience4j


// ── CyclicBarrier: "todos esperan a todos" y se REUTILIZA (por fases) ──
CyclicBarrier barrier = new CyclicBarrier(4, () -> log.info("Fase completada"));
barrier.await();   // cada hilo espera hasta que los 4 llegan; luego se reinicia
```

| Sincronizador | Idea | Reutilizable |
|---|---|---|
| `CountDownLatch` | Un hilo espera a que N terminen | ❌ (un solo uso) |
| `CyclicBarrier` | N hilos se esperan entre sí por fases | ✅ |
| `Semaphore` | Limitar accesos concurrentes a un recurso | ✅ |

---

## 🔟 Deadlock — cómo se produce, se detecta y se evita

**Las 4 condiciones de Coffman (deben darse las 4):** exclusión mutua, retención y espera (hold-and-wait), no expropiación, y espera circular.

```java
// ❌ Deadlock clásico: dos hilos cogen dos locks en ORDEN OPUESTO
// Hilo 1: transfer(A, B)          Hilo 2: transfer(B, A)
public void transfer(Account from, Account to, BigDecimal amt) {
    synchronized (from) {                 // Hilo1 tiene A, quiere B
        synchronized (to) {               // Hilo2 tiene B, quiere A → BLOQUEO ETERNO
            from.debit(amt); to.credit(amt);
        }
    }
}
```

**Solución 1 — orden global de locks** (siempre bloquear en el mismo orden, p.ej. por ID):
```java
public void transfer(Account from, Account to, BigDecimal amt) {
    Account first  = from.getId().compareTo(to.getId()) < 0 ? from : to;
    Account second = first == from ? to : from;
    synchronized (first) {          // ambos hilos bloquean SIEMPRE en el mismo orden
        synchronized (second) {     // → imposible espera circular → sin deadlock
            from.debit(amt); to.credit(amt);
        }
    }
}
```

**Solución 2 — `tryLock` con timeout** (rompe la condición "hold-and-wait"):
```java
if (lockA.tryLock(1, SECONDS)) {
    try {
        if (lockB.tryLock(1, SECONDS)) {
            try { ... } finally { lockB.unlock(); }
        } // no conseguí B → suelto A y reintento en vez de quedarme colgado
    } finally { lockA.unlock(); }
}
```

**Detección en producción:**
```bash
jstack <pid>                    # busca "Found one Java-level deadlock:" al final
# o jcmd <pid> Thread.print
```
> Un thread dump con `jstack` te dice exactamente qué dos hilos están en deadlock y qué lock espera cada uno. Es lo primero que miras si un servicio "se cuelga" sin CPU.

> **Livelock**: los hilos no están bloqueados pero se ceden el paso una y otra vez sin avanzar (como dos personas en un pasillo). **Starvation**: un hilo nunca consigue CPU/lock porque otros de más prioridad se lo llevan siempre.

---

## 1️⃣1️⃣ `ThreadLocal` — potente y peligroso

Da a **cada hilo su propia copia** de una variable. Spring lo usa por debajo para `SecurityContextHolder` (el usuario autenticado) y para el MDC de logs (correlationId).

```java
private static final ThreadLocal<String> correlationId = new ThreadLocal<>();

correlationId.set(request.getHeader("X-Correlation-Id"));   // solo visible en ESTE hilo
String id = correlationId.get();
// ... al terminar la petición:
correlationId.remove();   // ⚠️ IMPRESCINDIBLE con pools (ver abajo)
```

> ⚠️ **Trampa doble de entrevista:**
> 1. **Fuga de memoria / datos cruzados en pools**: como los hilos se reutilizan, si no haces `remove()`, la siguiente petición que caiga en ese hilo **verá el valor del usuario anterior**. En banca eso es un incidente de seguridad grave. Por eso los filtros limpian el `ThreadLocal` en un `finally`.
> 2. **Se rompe con código reactivo / async / virtual threads**: si la ejecución salta de hilo (WebFlux, `@Async`, `CompletableFuture`), el `ThreadLocal` no viaja con ella. Ahí se usan `Context` de Reactor o `ScopedValue` (Java 21+).

---

## 1️⃣2️⃣ Virtual Threads / Project Loom (Java 21) — lo moderno, cae mucho ahora

**El problema que resuelven:** los hilos de plataforma (los de siempre) son caros (~1MB cada uno), así que no puedes tener millones. Por eso inventamos WebFlux para no bloquear. Los **virtual threads** son hilos ligerísimos gestionados por la JVM: puedes crear **millones**, y cuando uno se bloquea en I/O, la JVM lo "desmonta" del hilo real y monta otro. Resultado: **escribes código bloqueante simple y escala como si fuera reactivo**.

```java
// Crear millones sale gratísimo
try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
    IntStream.range(0, 1_000_000).forEach(i ->
        executor.submit(() -> {
            var response = blockingHttpCall();   // "bloquea", pero libera el hilo real
            return response;
        }));
}   // un hilo virtual POR TAREA — impensable con hilos de plataforma
```

```yaml
# Spring Boot 3.2+ : activarlos para Tomcat/@Async con una línea
spring:
  threads:
    virtual:
      enabled: true
```

| | Platform Thread | Virtual Thread |
|---|---|---|
| Coste | ~1 MB, caro | Unos bytes, baratísimo |
| Cuántos | Miles | Millones |
| Gestión | Sistema operativo | JVM |
| Bueno para | CPU-bound | **I/O-bound bloqueante** |
| Se "poolean" | Sí | **NO** — creas uno por tarea |

> ⚠️ **Pinning**: si un virtual thread se bloquea dentro de un bloque `synchronized` o en una llamada nativa, queda "clavado" a su hilo portador y pierdes la ventaja. Con virtual threads se prefiere `ReentrantLock` a `synchronized`.

> 💬 **Para el entrevistador:** *"Los virtual threads de Java 21 te dan la escalabilidad de la programación reactiva pero con código bloqueante normal, mucho más fácil de leer y depurar. En Spring Boot 3.2 se activan con `spring.threads.virtual.enabled=true`. Son ideales para servicios I/O-bound. El único cuidado es el 'pinning' con `synchronized`, donde conviene usar `ReentrantLock`."*

---

## 1️⃣3️⃣ Concurrencia dentro de Spring — lo que realmente usas a diario

**Los beans singleton se comparten entre TODOS los hilos → deben ser stateless.**
```java
// ❌ PELIGRO: campo mutable en un singleton → race condition entre peticiones
@Service
public class PaymentService {
    private BigDecimal lastAmount;   // ❌ compartido por todos los hilos → datos cruzados
    public void process(PaymentRequest r) { this.lastAmount = r.getAmount(); ... }
}

// ✅ Correcto: sin estado mutable. Todo lo que varía va como variable local o parámetro.
@Service
public class PaymentService {
    public void process(PaymentRequest r) {
        BigDecimal amount = r.getAmount();   // variable local → una por hilo, segura
        ...
    }
}
```
> Los `@Service`, `@Repository`, `@Controller` son singletons y los ejecutan muchos hilos a la vez. Regla: **sin estado mutable en campos**. Las dependencias inyectadas (otros beans) sí, porque son inmutables tras el arranque.

**`@Async` — recordatorio de las dos trampas** (ya en `02_JAVA_SPRING.md`):
```java
@Async("paymentExecutor")
public CompletableFuture<Void> notify(String to) { ... }
// Trampa 1: no funciona por self-invocation (llamar al método desde el mismo bean → salta el proxy)
// Trampa 2: define TU executor; el SimpleAsyncTaskExecutor por defecto NO poolea (crea hilos sin límite)
```

**`@Transactional` y los hilos:** una transacción vive en **un hilo**. Si lanzas trabajo a otro hilo (`@Async`, `CompletableFuture`), ese trabajo **NO** está en la transacción del que lo llamó → se commitea/rollbackea por separado. No repartas una misma transacción entre hilos.

---

## 1️⃣4️⃣ `wait()` / `notify()` — el clásico de libro (por si lo piden)

Bajo nivel: casi nunca lo escribes (usas `BlockingQueue`, latches...), pero lo preguntan para ver fundamentos.

```java
synchronized (lock) {
    while (!condition) {      // SIEMPRE en while, nunca en if (spurious wakeups)
        lock.wait();          // libera el lock y duerme hasta notify()
    }
    // condición cumplida
}

synchronized (lock) {
    condition = true;
    lock.notifyAll();         // despierta a los que esperan (prefiere notifyAll a notify)
}
```
> Tres reglas: (1) siempre dentro de `synchronized` sobre el mismo objeto, (2) `wait()` siempre en un bucle `while` por los despertares espurios, (3) prefiere `notifyAll()` a `notify()` salvo que sepas exactamente qué haces.

---

## 🎯 Escenario integrador — "Procesa 10.000 pagos en paralelo sin reventar la máquina"

```java
@Service
public class BulkPaymentProcessor {

    // Pool acotado: nunca más de 50 hilos, cola de 500, backpressure con CallerRuns
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(
        20, 50, 60, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(500),
        new ThreadPoolExecutor.CallerRunsPolicy());

    private final AtomicInteger ok  = new AtomicInteger();
    private final AtomicInteger ko  = new AtomicInteger();

    public BulkResult processAll(List<Payment> payments) {
        List<CompletableFuture<Void>> futures = payments.stream()
            .map(p -> CompletableFuture
                .runAsync(() -> paymentService.process(p), pool)   // MI pool, no el común
                .thenRun(ok::incrementAndGet)
                .exceptionally(ex -> { ko.incrementAndGet(); return null; }))  // no propaga fallo
            .toList();

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();  // espera a todos
        return new BulkResult(ok.get(), ko.get());
    }
}
```
**Qué demuestras aquí:** pool acotado (no OOM), backpressure (`CallerRunsPolicy`), executor propio (no contaminas el commonPool), contadores atómicos, agregación con `allOf`, y aislamiento de fallos con `exceptionally` para que un pago roto no tumbe el lote.

---

## 📌 Preguntas trampa — respuestas de una frase

| Pregunta | Respuesta |
|---|---|
| ¿`volatile` hace `count++` seguro? | No, da visibilidad pero no atomicidad. Usa `AtomicInteger`. |
| ¿`sleep()` libera el lock? | No. `wait()` sí. |
| ¿`Executors.newFixedThreadPool` es seguro en prod? | No: cola ilimitada → riesgo de OOM. Define un `ThreadPoolExecutor` con cola acotada. |
| ¿`HashMap` es thread-safe? | No. Usa `ConcurrentHashMap`. |
| ¿`ConcurrentHashMap` hace atómico un check-then-act? | No; usa `putIfAbsent` / `computeIfAbsent`. |
| ¿Un `@Service` singleton es thread-safe? | Solo si es stateless (sin campos mutables). |
| ¿`thenApply` vs `thenCompose`? | `thenApply` transforma un valor; `thenCompose` encadena otro `Future` (flatMap). |
| ¿Puedo poolear virtual threads? | No; se crea uno por tarea. |
| ¿Se hereda un `ThreadLocal` a otro hilo? | No (salvo `InheritableThreadLocal`); ojo con pools y async. |
| ¿Cómo detecto un deadlock en prod? | `jstack <pid>` → "Found one Java-level deadlock". |
| ¿Cómo evito un deadlock por diseño? | Orden global de adquisición de locks, o `tryLock` con timeout. |
| ¿`StringBuilder` o `StringBuffer` en concurrencia? | `StringBuffer` es sincronizado; `StringBuilder` no. Pero casi siempre la variable es local → usa `StringBuilder`. |

---

## 🗣️ Guión de cierre para el entrevistador

> *"Cuando pienso en concurrencia clasifico el problema en visibilidad, atomicidad u ordenación. Para flags uso `volatile`; para contadores, `Atomic`; y cuando hay una sección crítica con varias operaciones, `synchronized` o `ReentrantLock` —este último si necesito `tryLock` con timeout para no arriesgar un bloqueo eterno."*
>
> *"Para lanzar trabajo en paralelo nunca creo hilos a mano: uso un `ThreadPoolExecutor` con cola acotada y una `CallerRunsPolicy` para tener backpressure, y combino resultados con `CompletableFuture`. En estructuras compartidas uso `ConcurrentHashMap` y sus métodos atómicos."*
>
> *"En Spring tengo presente que los beans singleton son compartidos, así que los mantengo stateless. Y para escalar servicios I/O-bound estoy usando virtual threads de Java 21, que me dan la escalabilidad de lo reactivo con código bloqueante mucho más legible."*