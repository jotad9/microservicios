# Caché en Spring y anotaciones típicas (preguntas de examen)

## Resumen rápido — ¿por qué cachear?
- Mejorar latencia y throughput evitando llamadas costosas (HTTP, DB, cálculos pesados).
- Reducir carga en servicios externos y bases de datos.
- Útil para datos con alta lectura y baja mutación (tipos de cambio, catálogos, configuraciones).

---

## 1) Abstracción de cache en Spring
Spring ofrece una abstracción de caché que desacopla tu código del proveedor concreto (ConcurrentMap, Caffeine, EhCache, Redis, Hazelcast, etc.).

- Habilitar: `@EnableCaching` en una clase `@Configuration`.
- Configurar un `CacheManager` (automático para muchos providers, o define uno propio).

```java
@Configuration
@EnableCaching
public class CacheConfig {
    // Ejemplo: definir CaffeineCacheManager o RedisCacheManager
}
```

---

## 2) Anotaciones principales
- `@Cacheable(cacheNames = "name", key = "#id", condition = "#id != null")`
  - Guarda el resultado del método en caché. Si existe la entrada, evita ejecutar el método y devuelve el valor cacheado.
  - Parámetros importantes: `cacheNames`/`value`, `key` (SpEL), `condition`, `unless`, `sync`.

- `@CachePut(cacheNames = "name", key = "#id")`
  - Ejecuta siempre el método y actualiza el valor en caché con el resultado. Útil para operaciones de actualización donde quieres devolver el nuevo valor y mantener la caché coherente.

- `@CacheEvict(cacheNames = "name", key = "#id", allEntries = false)`
  - Elimina entradas de la caché. `allEntries = true` elimina todo el cacheName. Útil en operaciones de borrado o cuando la mutación hace inválidos los datos cacheados.
  - `beforeInvocation = true` permite limpiar la caché antes de que el método se ejecute (útil si el método puede lanzar excepción y quieres asegurar el evict).

- `@Caching`
  - Combina varias operaciones de caché (`@Cacheable`, `@CacheEvict`, `@CachePut`) sobre un mismo método para casos complejos.

---

## 3) Ejemplos
```java
@Service
public class ProductService {

    @Cacheable(cacheNames = "products", key = "#id")
    public Product findById(Long id) {
        simulateSlowCall();
        return repo.findById(id).orElseThrow();
    }

    @CachePut(cacheNames = "products", key = "#product.id")
    public Product update(Product product) {
        Product saved = repo.save(product);
        return saved; // también actualiza la caché
    }

    @CacheEvict(cacheNames = "products", key = "#id")
    public void delete(Long id) {
        repo.deleteById(id);
    }
}
```

- Uso de `condition` y `unless`:
  - `condition` controla si se debería almacenar en caché (evaluado antes de ejecutar el método).
  - `unless` previene el almacenamiento basado en el resultado (evaluado después de ejecutar el método).

---

## 4) Claves (keys) y SpEL
- Por defecto la clave es una combinación de parámetros del método.
- Recomendado definir `key` explícitamente para evitar colisiones y mejorar claridad:
  - `key = "#userId + '_' + #currency"`
- Para objetos complejos, implementar `Serializable` o un `KeyGenerator` personalizado.

---

## 5) Consistencia y TTL
- La abstracción de Spring no define TTL; lo gestiona el proveedor (Redis, Caffeine, EhCache).
- Para datos que cambian ocasionalmente, usa TTL corto o mecanismos de invalidación explícita (`@CacheEvict`).
- En entornos distribuidos, usa un proveedor distribuido (Redis, Hazelcast) para que todas las instancias compartan la misma caché.

---

## 6) Buenas prácticas
- Cachear resultados idempotentes o con coste alto de obtención.
- No cachear datos críticos que requieren siempre última versión (saldos, confirmaciones de pago).
- Monitorizar aciertos/fallos (hit/miss) del proveedor para detectar problemas.
- Evitar caches gigantes que causen OOM — establecer límites y políticas de expiración.
- Documentar qué datos están cacheados y cuándo se invalidan.

---

## 7) Proveedores populares
- In-memory: Caffeine (recomendado por rendimiento y control de TTL/localidad), EhCache
- Distribuidos: Redis (más habitual en microservicios), Hazelcast, Infinispan

---

## 8) Anotaciones Spring más conocidas y para qué se usan (resumen rápido)
- `@Component` — marca un bean genérico para inyección.
- `@Service` — estereotipo para capa de negocio.
- `@Repository` — capa de acceso a datos; traducción de excepciones.
- `@Controller` / `@RestController` — controladores web (REST).
- `@Configuration` — clase que define `@Bean`.
- `@Bean` — método que produce un bean para el contexto.
- `@Autowired` / `@Inject` — inyección de dependencias.
- `@Qualifier` — elige entre varios beans del mismo tipo.
- `@Value` — inyecta propiedades de configuración.
- `@Profile` — habilita beans por perfil (dev/prod).
- `@Transactional` — controla transacciones (rollback, propagation).
- `@Async` — ejecuta métodos de forma asíncrona en executor.
- `@Scheduled` — tareas programadas.
- `@EnableCaching` — habilita la abstracción de caché.
- `@EnableAsync` — habilita procesamiento asíncrono.
- `@ControllerAdvice` / `@RestControllerAdvice` — manejo global de excepciones.
- `@Cacheable`, `@CachePut`, `@CacheEvict`, `@Caching` — operaciones de caché (ver sección arriba).
- `@Transactional(readOnly = true)` — optimización para consultas.
- `@Entity`, `@Table`, `@Id` — JPA / Hibernate mapping.
- `@Data`, `@Builder`, `@AllArgsConstructor` (Lombok) — reducir boilerplate.

---

## Consejos para examen/entrevista
- Explica por qué usas la caché y el trade-off con la consistencia.
- Menciona TTL y política de invalidación (evict vs put).
- Si te piden código, muestra `@Cacheable` con `key` explícito y una breve mención al `CacheManager`.

---

---

## Ejemplo concreto — leer un `id` cacheado (findById) y reutilizarlo en otro sitio

Supongamos que tienes un servicio con un método cacheado:

```java
@Service
public class ProductService {

    @Cacheable(cacheNames = "products", key = "#id")
    public Product findById(Long id) {
        // consulta costosa a BD o servicio externo
        return repo.findById(id).orElseThrow(() -> new NotFoundException(id));
    }
}
```

Opciones para mostrar ese objeto cacheado desde otro sitio sin forzar la recarga:

- Opción recomendada: llamar al propio servicio `productService.findById(id)` desde cualquier controlador/servicio.
  Spring detectará la entrada en caché y NO ejecutará la consulta si ya existe.

- Si necesitas leer la caché **sin** provocar la carga (por ejemplo un endpoint de "preview" que sólo muestra si hay caché): inyecta `CacheManager` y lee directamente:

```java
@Service
public class ProductCacheReader {
    private final CacheManager cacheManager;

    public ProductCacheReader(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public Optional<Product> getCachedProduct(Long id) {
        Cache cache = cacheManager.getCache("products");
        if (cache == null) return Optional.empty();
        Product p = cache.get(id, Product.class); // devuelve null si no existe
        return Optional.ofNullable(p);
    }

    // Fallback: devuelve del cache si existe, si no, carga (y queda cacheado por @Cacheable)
    public Product getOrLoad(Long id, ProductService productService) {
        Cache cache = cacheManager.getCache("products");
        if (cache != null) {
            Product p = cache.get(id, Product.class);
            if (p != null) return p;
        }
        return productService.findById(id);
    }
}
```

- Otra alternativa (read-through) si tu `Cache` implementa `get(key, Callable)`:

```java
Cache cache = cacheManager.getCache("products");
Product p = cache.get(id, () -> repo.findById(id).orElse(null));
```

Esto carga la entrada solo si no existe y devuelve el valor (y lo almacena en la caché, si el provider lo soporta).

Ejemplo de controlador que sólo devuelve si está en caché (no carga):

```java
@RestController
public class ProductController {
    private final ProductCacheReader cacheReader;

    public ProductController(ProductCacheReader cacheReader) {
        this.cacheReader = cacheReader;
    }

    @GetMapping("/products/{id}/cached-only")
    public ResponseEntity<Product> getIfCached(@PathVariable Long id) {
        return cacheReader.getCachedProduct(id)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).build());
    }
}
```

Notas importantes:
- Asegúrate de usar la misma clave que `@Cacheable` (si usaste `key = "#id"`, la clave será el `Long` id). Si la clave es compuesta, debes reproducir la misma expresión.
- Si usas Redis u otro proveedor distribuido, el objeto debe ser serializable o deberías configurar un serializador (p.ej. `Jackson2JsonRedisSerializer`).
- La abstracción de Spring Cache no permite listar claves; si necesitas ese comportamiento tendrás que usar la API específica del proveedor.
- Evita dispersar lógica de cache por toda la app: encapsula el acceso en un servicio para mantener coherencia.

Archivo creado automáticamente: `CACHE_Y_ANOTACIONES.md` — puedes moverlo o renombrarlo según prefieras.

