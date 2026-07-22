# 🤝 Trabajo en Equipo y Metodología

> [← Volver al índice](./README.md)

---

## Pregunta 31 — Documentar una API REST más allá de Swagger

**Lo que incluyo además del contrato OpenAPI:**

### Guía de integración:
```markdown
## Autenticación
- Obtener token: POST /auth/token con client_credentials
- Incluir en cada request: Authorization: Bearer <token>
- TTL del token: 15 minutos — renovar con refresh_token

## Idempotencia
- Incluir Idempotency-Key en TODOS los POST y PATCH
- Formato: UUID v4 generado por el cliente
- Misma key en < 24h → recibes la respuesta original cacheada

## Paginación
- Cursor-based pagination (no offset) para datasets grandes
- Cursor en header X-Next-Cursor
- Máximo 100 items por página
```

### Runbook de errores:
```markdown
| Código | Significado | Qué hacer |
|--------|-------------|-----------|
| 400 INVALID_IBAN | IBAN con formato incorrecto | Validar con Mod-97 antes de enviar |
| 409 DUPLICATE | Idempotency-Key ya usada con datos diferentes | Nueva Idempotency-Key |
| 429 RATE_LIMITED | Límite de requests superado | Esperar Retry-After header |
| 503 UNAVAILABLE | Mantenimiento | Consultar developer.bank.com/status |
```

### Otros elementos obligatorios:
- **Colección Postman / Bruno** con entornos (dev, pre, prod) y ejemplos reales
- **Changelog versionado** — qué cambió entre v1 y v2, cuándo se retira cada versión
- **SLA documentado**: rate limit, latencia garantizada, ventana de mantenimiento
- **Eventos de Kafka** que publica/consume el servicio (no solo REST)

---

## Pregunta 32 — Desacuerdo técnico con un compañero

**Situación real:**

En el `order-service`, tuve un desacuerdo sobre si usar REST síncrono o Kafka asíncrono para comunicar con el `notification-service`.

Mi compañero: *"REST es más simple y ya tenemos el cliente Feign."*

Yo: *"Si `notification-service` está caído, el pedido también falla. No deberían estar acoplados."*

**Cómo lo resolví:**

1. **Llevé datos, no opiniones:** ¿Qué pasa si `notification-service` cae? Con REST, el pedido falla. Con Kafka, el pedido se crea y la notificación se reintenta.

2. **Propuse un spike técnico corto** (2 horas) para implementar ambas opciones en una rama y ver la diferencia real.

3. **Documenté la decisión con un ADR** (Architecture Decision Record) con sus trade-offs — para que futuros miembros entiendan el razonamiento.

4. **Resultado:** acordamos Kafka. Yo propuse encapsular la complejidad en un módulo compartido para reducir la fricción que le preocupaba a mi compañero.

> La clave: separar el ego del debate técnico y orientar la conversación a criterios objetivos.

---

## Pregunta 33 — Deuda técnica vs. nuevas funcionalidades

**Error más común:** tratar la deuda técnica como algo "interno" que el PO no puede ver.

**Estrategia — traducir deuda a impacto de negocio:**

```
❌ "Necesitamos refactorizar el módulo de pagos"
   → El PO no entiende el valor

✅ "El módulo de pagos tiene deuda técnica que hace que cada nueva
   forma de pago tarde 3 días. Si lo refactorizamos (2 semanas),
   las siguientes 5 features tardarán 1 día cada una.
   → Recuperamos la inversión en 2 meses."
```

**Técnicas concretas:**

1. **Definition of Done incluye deuda:** ningún PR puede introducir deuda técnica sin un ticket creado y estimado.

2. **Regla del Boy Scout:** cada PR puede incluir hasta 20% de refactoring del código que toca, sin ticket separado.

3. **SonarQube Quality Gate:** el pipeline falla si se introducen nuevos code smells críticos o vulnerabilidades.

4. **Deuda crítica = riesgo regulatorio:** en banca, un incidente de seguridad tiene coste real (sanciones del Banco de España, PCI DSS). Esto sí hace que el PO la priorice.

5. **Nunca acumular silenciosamente:** si el PO decide no priorizar tras tener la información, lo acepto y lo documento. Pero nunca hago "trabajo de noche" sin visibilidad del equipo.

