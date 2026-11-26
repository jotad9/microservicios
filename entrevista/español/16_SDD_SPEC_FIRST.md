# Spec First con SDD y Spec Kit: flujo profesional

En este enfoque **la spec es el punto de partida** y todo lo demás se deriva de ella: plan técnico, contrato OpenAPI, tareas y código. Un programador profesional que trabaja con SDD no "le pide cosas a la IA": **redacta requisitos precisos, los hace trazables y revisa cada artefacto antes de pasar al siguiente**.

La diferencia entre un prompt amateur y uno profesional:

| Amateur | Profesional |
|---------|-------------|
| "Haz una API de pedidos" | Actores, casos de uso numerados, reglas de negocio numeradas, casos límite, fuera de alcance, criterios de aceptación |
| Mezcla negocio y tecnología | Spec sin tecnología; la tecnología solo en `plan` |
| Acepta lo que genera la IA | Revisa con checklist y exige trazabilidad |
| Reglas implícitas | Cada regla con ID (RN-01...) que aparece en spec, contrato, tareas y tests |

## 1. Idea clave

```
spec.md (qué y por qué: CU + RN + criterios de aceptación)
   ↓
plan.md + data-model.md + contracts/openapi.yaml (cómo)
   ↓
tasks.md (pasos ejecutables, cada uno trazado a CU/RN)
   ↓
código + tests
```

- Si cambia una regla de negocio, **cambias la spec** y regeneras plan, contrato y tareas.
- El contrato OpenAPI es un **resultado** de la spec, no una entrada.
- Todo es flexible hasta que apruebas el contrato; a partir de ahí se congela.

## 2. Preparación

```bash
# Requiere Python 3.11+ y uv
uvx --from git+https://github.com/github/spec-kit.git specify init orders-service

# En un proyecto existente
specify init . --ai claude
```

Revisa en la documentación oficial las opciones vigentes del flag `--ai`, porque cambian con frecuencia.

```
.specify/memory/constitution.md
specs/001-gestion-pedidos/
  spec.md
  plan.md
  research.md
  data-model.md
  contracts/openapi.yaml
  quickstart.md
  tasks.md
```

## 3. Convención de IDs (la base de la trazabilidad)

Antes de escribir prompts, fija una convención y úsala siempre:

| Prefijo | Significa | Ejemplo |
|---------|-----------|---------|
| `CU-xx` | Caso de uso | CU-01 Crear pedido |
| `RN-xx` | Regla de negocio | RN-03 Solo se cancela en CREADO o PAGADO |
| `CA-xx` | Criterio de aceptación | CA-03 |
| `EC-xx` | Caso límite | EC-02 |
| `NFR-xx` | Requisito no funcional medible | NFR-01 p95 < 300 ms |

Con esto, cualquier artefacto (contrato, tarea, test) puede decir "implementa RN-03" y `/speckit.analyze` puede detectar lo que falta.

## 4. Flujo paso a paso con prompts profesionales

### Paso 1: `/speckit.constitution`

Reglas **transversales** del proyecto, que valen para todas las features. Se hace una vez y se versiona.

```
/speckit.constitution

Principios no negociables del proyecto:

1. Arquitectura
   - Java 21, Spring Boot 3, arquitectura hexagonal (domain / application / infrastructure).
   - El dominio no depende de Spring, JPA ni de ninguna librería de infraestructura.

2. API y contrato
   - La API se describe en OpenAPI 3.0.3 en specs/<feature>/contracts/openapi.yaml.
   - Los controladores implementan las interfaces generadas con openapi-generator
     (interfaceOnly=true). Nunca se editan a mano los modelos generados.
   - Errores en formato RFC 7807 (application/problem+json) con un catálogo de códigos
     de error estable (campo "code").
   - Toda regla de negocio violada devuelve 409 o 422 con su código de error asociado;
     los errores de formato devuelven 400.

3. Calidad
   - TDD: los tests de cada regla de negocio se escriben antes de la implementación.
   - JUnit 5 + Mockito para unitarios; Testcontainers (PostgreSQL) para integración.
   - Test de contrato por cada endpoint contra el openapi.yaml.
   - Cobertura mínima del 80% en dominio y aplicación.
   - Trazabilidad: cada test referencia en su nombre o @DisplayName el ID de la regla
     (RN-xx) o caso de uso (CU-xx) que verifica.

4. Persistencia
   - JPA/Hibernate, migraciones con Flyway, nunca ddl-auto en producción.

5. Observabilidad y seguridad
   - Logs estructurados con correlationId; sin datos personales en logs.
   - Validación de entrada en el borde (Bean Validation derivada del contrato).

6. Proceso
   - No se implementa nada que no esté en spec.md. Si falta algo, se pregunta, no se asume.
```

### Paso 2: `/speckit.specify`

Describes **qué** y **por qué**, con actores, casos de uso, reglas de negocio y límites. **Sin tecnología**: nada de Spring, JPA, REST, endpoints, tablas ni JSON.

```
/speckit.specify

## Contexto y objetivo
Tienda online de ropa deportiva. Hoy los pedidos se gestionan manualmente por correo y
hay errores de stock y cancelaciones fuera de plazo. Objetivo: que el cliente gestione
sus pedidos de forma autónoma y que el equipo de logística confíe en el estado de cada pedido.

## Actores
- Cliente: persona autenticada que compra.
- Logística: equipo interno que marca pedidos como enviados.

## Glosario
- Pedido: conjunto de artículos que un cliente compra en una sola operación.
- Artículo de pedido: referencia de producto (SKU) con cantidad.
- Estados del pedido: CREADO, PAGADO, ENVIADO, CANCELADO.

## Casos de uso
- CU-01 Crear pedido: el cliente crea un pedido con uno o varios artículos.
- CU-02 Consultar pedido: el cliente ve el detalle y estado de uno de sus pedidos.
- CU-03 Listar pedidos: el cliente lista sus pedidos, filtrando por estado, con paginación.
- CU-04 Cancelar pedido: el cliente cancela un pedido que aún no ha sido enviado.
- CU-05 Marcar como enviado: Logística marca un pedido PAGADO como ENVIADO.

## Reglas de negocio
- RN-01 Un pedido debe contener al menos un artículo.
- RN-02 La cantidad de cada artículo debe ser un entero mayor o igual a 1.
- RN-03 Un pedido no puede contener el mismo SKU repetido; las cantidades se agrupan.
- RN-04 Todo pedido nuevo nace en estado CREADO.
- RN-05 Solo se puede cancelar un pedido en estado CREADO o PAGADO.
- RN-06 Un pedido ENVIADO o CANCELADO no admite más cambios de estado.
- RN-07 Un cliente solo puede ver y cancelar sus propios pedidos.
- RN-08 Un pedido solo puede marcarse como ENVIADO si está PAGADO.
- RN-09 Al cancelar un pedido se registra la fecha y el motivo (opcional, máx. 200 caracteres).

## Casos límite
- EC-01 Cancelar un pedido ya cancelado: debe informar que ya estaba cancelado (sin cambios).
- EC-02 Dos cancelaciones simultáneas del mismo pedido: solo una tiene efecto.
- EC-03 Consultar un pedido de otro cliente: se comporta como si no existiera.
- EC-04 Listado sin pedidos: devuelve una lista vacía, no un error.

## Criterios de aceptación (Given/When/Then)
- CA-01 (CU-01, RN-01, RN-04) Given un cliente con al menos un artículo válido, When crea
  el pedido, Then recibe su identificador y el estado CREADO.
- CA-02 (RN-01) Given una petición sin artículos, When se intenta crear, Then se rechaza
  indicando que el pedido debe tener al menos un artículo.
- CA-03 (RN-05, RN-06) Given un pedido ENVIADO, When el cliente intenta cancelarlo,
  Then se rechaza con el motivo "no cancelable por estar enviado".
- CA-04 (RN-07, EC-03) Given un pedido de otro cliente, When se consulta, Then se
  responde como no encontrado.

## Requisitos no funcionales (medibles, sin tecnología)
- NFR-01 El listado responde en menos de 300 ms para el percentil 95 con hasta 10.000 pedidos por cliente.
- NFR-02 Los cambios de estado quedan auditados con fecha y actor.

## Fuera de alcance
- Pagos, gestión de stock, devoluciones y notificaciones por correo.
```

**Por qué funciona:** actores, IDs, casos límite y fuera de alcance dejan a la IA muy poco margen para inventar. Los criterios de aceptación enlazan con CU y RN, así que la trazabilidad nace aquí.

#### Cómo funcionan los criterios de aceptación

Un criterio de aceptación (CA) es una **condición verificable** que dice cuándo un caso de uso o una regla de negocio está bien implementada. Responde a: "¿cómo sé que esto funciona?".

- La **regla de negocio** (RN) dice *qué debe cumplirse*: "no se puede cancelar un pedido enviado".
- El **criterio de aceptación** (CA) dice *cómo se comprueba*: un escenario concreto con datos de partida y resultado esperado.

Un buen CA cumple esto:

- Es **concreto y observable**: se puede comprobar sin interpretar ("se rechaza con el motivo X", no "funciona correctamente").
- Es **independiente de la tecnología**: habla de lo que ve el usuario o el sistema, no de endpoints ni de tablas.
- Está **enlazado** a los CU y RN que verifica (`CA-03 (RN-05, RN-06)`).
- Es **un solo escenario**: si necesitas "y además...", son dos CA.

Qué se hace después con ellos:

| Fase | Uso del CA |
|------|-----------|
| `plan` | Define qué respuestas y errores debe tener el contrato |
| `tasks` | Genera una tarea de test por cada CA |
| `implement` | El CA se convierte en un test automatizado (unitario, de integración o de contrato) |
| Revisión | Es la lista contra la que compruebas que la feature está terminada |

#### Cómo funciona Given / When / Then

Es un formato (también llamado Gherkin o BDD) para escribir un CA como un escenario de tres partes:

| Parte | Significa | Pregunta que responde |
|-------|-----------|----------------------|
| **Given** (dado) | El estado inicial o contexto | ¿Cuál es la situación de partida? |
| **When** (cuando) | La acción que ocurre | ¿Qué hace el actor? |
| **Then** (entonces) | El resultado esperado | ¿Qué debe pasar? |

Se pueden encadenar condiciones con **And**:

```
Given un pedido en estado ENVIADO
  And que pertenece al cliente autenticado
When el cliente intenta cancelarlo
Then se rechaza la operación
  And se informa de que no es cancelable por estar enviado
  And el estado del pedido sigue siendo ENVIADO
```

Reglas para escribirlos bien:

1. **Given** describe estado, no acciones: "Given un pedido ENVIADO", no "Given el cliente crea un pedido y logística lo envía".
2. **When** tiene una sola acción.
3. **Then** describe resultados observables, incluidos los efectos que **no** deben ocurrir (el estado no cambia).
4. Un escenario por regla o caso límite; usa varios escenarios para cubrir caminos felices y de error.

Ejemplos completos para el caso de pedidos:

```
CA-01 (CU-01, RN-01, RN-04) Camino feliz
Given un cliente autenticado con un artículo válido de cantidad 2
When crea el pedido
Then recibe el identificador del pedido
  And el estado del pedido es CREADO

CA-02 (RN-01) Error de validación
Given un cliente autenticado sin ningún artículo
When intenta crear el pedido
Then se rechaza indicando que el pedido debe tener al menos un artículo
  And no se crea ningún pedido

CA-05 (RN-05) Camino feliz de cancelación
Given un pedido en estado PAGADO del cliente autenticado
When el cliente lo cancela indicando un motivo
Then el estado pasa a CANCELADO
  And se registran la fecha y el motivo de la cancelación

CA-06 (EC-01) Caso límite: cancelación repetida
Given un pedido ya en estado CANCELADO
When el cliente intenta cancelarlo de nuevo
Then se informa de que ya estaba cancelado
  And no se modifica ningún dato del pedido
```

Cómo se traduce un CA a un test (en la fase `implement`):

```java
@Test
@DisplayName("CA-03 [RN-05][RN-06] No se puede cancelar un pedido ENVIADO")
void cancelShippedOrderIsRejected() {
    // Given
    Order order = anOrder().withStatus(OrderStatus.SHIPPED).build();
    // When
    Throwable error = catchThrowable(() -> order.cancel("cambio de opinión"));
    // Then
    assertThat(error).isInstanceOf(OrderNotCancellableException.class);
    assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
}
```

Los comentarios `// Given`, `// When` y `// Then` del test reproducen el escenario de la spec, y el `@DisplayName` lleva los IDs, de modo que la trazabilidad llega hasta el código.

Cómo pedírselo a la IA en el prompt de `/speckit.specify`:

```
Redacta los criterios de aceptación en formato Given/When/Then, uno por escenario.
Cubre por cada caso de uso el camino feliz y al menos un camino de error, y enlaza
cada criterio con los CU y RN que verifica. No menciones endpoints, tablas ni códigos HTTP.
```

### Paso 3: `/speckit.clarify`

No lo lances en vacío: dirige a la IA a los puntos débiles.

```
/speckit.clarify

Revisa spec.md y pregúntame, antes de pasar al plan, por todo lo que sea ambiguo en:
- Reglas de negocio que se contradigan o dejen huecos entre estados (matriz de transiciones).
- Casos límite no cubiertos (concurrencia, idempotencia, datos duplicados).
- Permisos: qué puede hacer cada actor y qué ve en caso de no tener acceso.
- Límites numéricos (máximo de artículos por pedido, tamaño de página).
- Requisitos no funcionales sin umbral medible.
Haz las preguntas de una en una y registra cada respuesta en la spec con su ID.
```

Salida esperable: decisiones nuevas como "máximo 50 artículos por pedido" (RN-10) o "tamaño de página por defecto 20, máximo 100". Revisa que se hayan añadido a la spec con ID.

### Paso 4: `/speckit.plan`

Aquí entra la tecnología y se **genera el contrato OpenAPI**. Un profesional exige trazabilidad y decisiones de diseño explícitas.

```
/speckit.plan

## Stack
Java 21, Spring Boot 3.3, Maven, PostgreSQL 16, JPA/Hibernate, Flyway,
openapi-generator-maven-plugin (interfaceOnly=true, useSpringBoot3=true).

## Contrato (contracts/openapi.yaml, OpenAPI 3.0.3)
- Genera un endpoint por cada CU-01..CU-05 y anota en la descripción de cada operación
  los CU y RN que cubre (por ejemplo "Cubre CU-04, RN-05, RN-06").
- operationId en camelCase, tags por recurso, rutas en plural y minúsculas.
- Schemas reutilizables en components (Order, OrderItem, CreateOrderRequest, OrderPage, Problem).
- Validaciones en el schema: required, minItems, minimum, maxLength, enum.
- Listado: paginación (page, size con máximo) y filtro por status.
- Incluye ejemplos para cada respuesta.

## Catálogo de errores
Tabla RN -> HTTP -> code, en application/problem+json:
- RN-01, RN-02, RN-03 -> 400 (INVALID_ORDER).
- RN-05, RN-06, RN-08 -> 409 (ORDER_STATE_CONFLICT).
- RN-07 / EC-03 -> 404 (ORDER_NOT_FOUND).
Documenta cada código en el contrato.

## Diseño
- Hexagonal: domain (Order, OrderStatus con la máquina de estados), application
  (casos de uso: CreateOrder, GetOrder, ListOrders, CancelOrder, ShipOrder),
  infrastructure (adaptador web, adaptador JPA).
- Las reglas de negocio viven en el dominio, no en el controlador ni en la BD.
- Concurrencia (EC-02): control optimista con @Version.
- Auditoría (NFR-02): tabla de histórico de estados.

## Entregables
- research.md: decisiones y alternativas descartadas (por ejemplo, control optimista vs bloqueo).
- data-model.md: entidades y relaciones.
- quickstart.md: escenarios de validación manual con curl.
- Una matriz de trazabilidad CU/RN -> endpoint -> componente de dominio.
```

### Paso 5: revisión humana del contrato (parada obligatoria)

Antes de seguir, revisa y corrige `openapi.yaml`. Es lo que más cuesta cambiar después.

- [ ] Cada CU tiene su endpoint y cada RN tiene su efecto (validación o error).
- [ ] Nombres de rutas y `operationId` coherentes.
- [ ] Respuestas completas (201, 400, 404, 409...) con el schema `Problem` y su `code`.
- [ ] Validaciones del schema alineadas con las RN (`minItems`, `minimum`, `maxLength`).
- [ ] Paginación y filtros como parámetros, con límites.
- [ ] Sin campos ni endpoints que la spec no pida.
- [ ] Ejemplos realistas.
- [ ] Seguridad declarada (esquema de autenticación) si aplica.

Corrección de un error de la IA: editas el YAML. Cambio de comportamiento: actualizas también `spec.md`.

Puedes automatizar parte del control con Spectral (lint del contrato) en el build.

### Paso 6: `/speckit.tasks`

```
/speckit.tasks

Genera las tareas con estas reglas:
- Enfoque TDD: para cada RN y CA, primero la tarea del test y después la de implementación.
- Cada tarea debe indicar entre corchetes los IDs que cubre, por ejemplo [CU-04][RN-05].
- Marca [P] las tareas paralelizables y respeta dependencias (dominio antes que adaptadores).
- Incluye tareas explícitas de: configuración del plugin de OpenAPI, migraciones Flyway,
  tests de contrato, manejo global de errores problem+json y lint del contrato.
- Una tarea = un cambio pequeño y revisable (un commit).
```

Ejemplo de resultado:

```
Fase 1 - Setup
 T001 Configurar openapi-generator-maven-plugin y generar interfaces
 T002 [P] Flyway + Testcontainers
 T003 [P] Spectral en el build
Fase 2 - Dominio (TDD)
 T004 [P] Tests de Order: [RN-01][RN-02][RN-03][RN-04]
 T005 [P] Tests de transiciones de estado: [RN-05][RN-06][RN-08]
 T006 Implementar Order y OrderStatus
Fase 3 - Aplicación e infraestructura
 T007 Casos de uso CreateOrder y CancelOrder [CU-01][CU-04]
 T008 Adaptador JPA + migración V1 [NFR-02]
 T009 Control optimista [EC-02]
 T010 OrdersController implements OrdersApi
 T011 Manejo global de errores problem+json (catálogo de códigos)
Fase 4 - Verificación
 T012 Tests de contrato y de integración por CA-01..CA-04
```

### Paso 7: `/speckit.analyze`

```
/speckit.analyze

Verifica la trazabilidad completa y dime, en tabla, si hay:
- RN, CU o CA de spec.md sin tarea ni endpoint.
- Tareas o endpoints que no respondan a ningún requisito de la spec.
- Contradicciones entre constitution, spec, plan y openapi.yaml.
- Códigos de error del contrato que no estén en el catálogo del plan.
No modifiques nada: solo informa.
```

Corrige los hallazgos (en la spec, el plan o el contrato según corresponda) y repite hasta que salga limpio.

### Paso 8: `/speckit.implement`

```
/speckit.implement

Ejecuta las tareas por fases en orden. Reglas:
- Después de cada fase, ejecuta mvn clean verify y detente si falla algo.
- No modifiques openapi.yaml ni spec.md; si encuentras una incoherencia, para y
  descríbela en lugar de resolverla por tu cuenta.
- Un commit por tarea con el formato "T0xx [RN-xx]: descripción".
- Al terminar cada fase, resume qué RN/CU quedan cubiertos y con qué tests.
```

Comandos que correrá (o que puedes lanzar tú para verificar):

```bash
mvn clean generate-sources   # genera interfaces *Api y modelos desde openapi.yaml
mvn clean verify             # compila, tests unitarios y de integración
```

Desde aquí el contrato está **congelado**.

## 4.1 Qué crea o modifica cada comando

Referencia rápida de qué ficheros aparecen (o cambian) tras cada comando. Los nombres exactos pueden variar según la versión de Spec Kit, así que compruébalo en tu repo tras ejecutar cada paso.

| Comando | Crea | Modifica | Notas |
|---------|------|----------|-------|
| `specify init` | `.specify/` (plantillas, scripts, `memory/constitution.md` vacía) y la carpeta de comandos de tu agente | | Se ejecuta en terminal, no en el agente |
| `/speckit.constitution` | | `.specify/memory/constitution.md` | Reglas transversales del proyecto |
| `/speckit.specify` | Rama nueva (`001-gestion-pedidos`), carpeta `specs/001-gestion-pedidos/` y `spec.md`. En algunas versiones también un checklist de calidad de la spec | | Aquí nace la spec con CU, RN y criterios de aceptación. **No existe aún `contracts/`** |
| `/speckit.clarify` | | `spec.md` (añade una sección de clarificaciones con las respuestas) | No crea ficheros nuevos |
| `/speckit.plan` | `plan.md`, `research.md`, `data-model.md`, **`contracts/openapi.yaml`** (la carpeta `contracts/` se crea aquí), `quickstart.md` | El fichero de contexto del agente (por ejemplo `CLAUDE.md`) con el stack elegido | Aquí nace el contrato OpenAPI |
| `/speckit.tasks` | `tasks.md` | | Lista de tareas con dependencias y marcas `[P]` |
| `/speckit.analyze` | | Nada (solo informa) | Informe de consistencia entre artefactos |
| `/speckit.implement` | Código fuente, tests, migraciones | `tasks.md` (marca las tareas completadas) | El plugin de OpenAPI genera las interfaces en `target/generated-sources` al ejecutar Maven |

### Evolución de la carpeta de la feature

Tras `/speckit.specify`:

```
specs/001-gestion-pedidos/
  spec.md
```

Tras `/speckit.plan`:

```
specs/001-gestion-pedidos/
  spec.md
  plan.md
  research.md
  data-model.md
  quickstart.md
  contracts/
    openapi.yaml
```

Tras `/speckit.tasks`:

```
specs/001-gestion-pedidos/
  ...lo anterior
  tasks.md
```

### Qué decide cada fichero

- `spec.md`: **qué** y **por qué** (negocio). Nace en `specify`.
- `plan.md`: **cómo** (stack, arquitectura, decisiones). Nace en `plan`.
- `contracts/openapi.yaml`: **interfaz de la API**. Nace en `plan`, lo revisas, y se congela.
- `data-model.md`: entidades y relaciones. Nace en `plan`.
- `tasks.md`: pasos ejecutables. Nace en `tasks`.

Por eso el contrato **no puede salir de `specify`**: ahí aún no hay decisiones técnicas. Si en tu prompt de `plan` no pides el contrato explícitamente, la IA puede generar uno más genérico o con otro formato, así que indícale OpenAPI 3 y la ruta `contracts/openapi.yaml`.

## 5. Matriz de trazabilidad (lo que revisa un profesional)

| Requisito | Endpoint | Dominio | Test |
|-----------|----------|---------|------|
| CU-01, RN-01..04 | `POST /orders` | `Order.create` | `CreateOrderTest` [RN-01]... |
| CU-04, RN-05, RN-06 | `POST /orders/{id}/cancel` | `Order.cancel` | `CancelOrderTest` [RN-05] |
| CU-02, RN-07 | `GET /orders/{id}` | `GetOrder` | `GetOrderSecurityTest` [RN-07] |

Si alguna fila queda vacía, falta algo por implementar o sobra algo por quitar.

## 6. Cuando algo cambia

| Qué cambia | Dónde editas | Qué regeneras |
|------------|--------------|---------------|
| Regla de negocio | `spec.md` | plan, contrato, tasks |
| Error del contrato generado (nombre, tipo, código) | `openapi.yaml` | tasks si afecta |
| Decisión técnica (BD, librería) | `plan.md` | tasks |
| Nuevo requisito | `spec.md` + `/speckit.clarify` | plan, contrato, tasks |

Regla: **la spec manda**. Si editas el contrato por un cambio de comportamiento y no actualizas la spec, estás haciendo contract first sin darte cuenta.

## 7. Hábitos de un profesional con SDD

- Una feature = una rama = una carpeta `specs/NNN-...`.
- Revisa los artefactos como si fueran código: PR de la spec y el plan antes de implementar.
- La spec se escribe para que la entienda negocio; el plan, para ingeniería.
- Reglas de negocio siempre con ID y siempre con criterio de aceptación.
- Los casos límite se piensan al especificar (concurrencia, duplicados, permisos), no al depurar.
- Define lo que está **fuera de alcance**: evita que la IA añada funcionalidad no pedida.
- Pide a la IA que pregunte (`clarify`) en lugar de que asuma.
- Exige trazabilidad: ningún test, tarea o endpoint sin requisito, ningún requisito sin test.
- Itera sobre la spec, no sobre el código: si el resultado no te gusta, ajusta spec/plan y regenera.

## 8. Errores comunes

- Meter tecnología en `/speckit.specify`.
- Reglas de negocio sin ID ni criterio de aceptación.
- Saltarse `/speckit.clarify` o lanzarlo sin dirigirlo.
- No revisar el `openapi.yaml` generado.
- Cambiar el contrato a mano y dejar la spec desactualizada.
- Lanzar `/speckit.implement` sin pasar `/speckit.analyze`.
- Mezclar varias features en una misma carpeta `specs/NNN-...`.
- No definir qué queda fuera de alcance.

## 9. Resumen

1. `constitution`: reglas transversales (arquitectura, calidad, errores, proceso).
2. `specify`: contexto, actores, CU, RN, casos límite, criterios de aceptación, NFR y fuera de alcance, todo con IDs y sin tecnología.
3. `clarify` dirigido: elimina ambigüedades.
4. `plan`: stack, contrato OpenAPI generado con trazabilidad, catálogo de errores y diseño.
5. Revisión humana del contrato.
6. `tasks` con TDD y trazabilidad, `analyze` para verificar, `implement` por fases con `mvn verify`.