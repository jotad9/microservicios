# 🔐 Seguridad + SWIFT / SEPA / ISO 20022

> [← Volver al índice](./README.md)

---

## Pregunta 19 — Autenticación y autorización entre microservicios

**Arquitectura en capas:**

```
Internet → [API Gateway] → valida JWT del usuario
                │
                │ mTLS (certificados mutuos)
                ▼
         [Microservicios internos]
         se comunican entre sí con tokens de servicio (client_credentials)
         el JWT del usuario solo viaja como header interno (ya validado)
```

**OAuth2 + JWT para peticiones de usuario:**
```java
@Bean
public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    http
        .oauth2ResourceServer(oauth2 -> oauth2
            .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter()))
        )
        .authorizeHttpRequests(auth -> auth
            .requestMatchers("/v1/payments/**").hasAuthority("SCOPE_payments:write")
            .requestMatchers("/v1/accounts/**").hasAuthority("SCOPE_accounts:read")
            .anyRequest().authenticated()
        );
    return http.build();
}
```

**mTLS entre microservicios internos:**
```yaml
server:
  ssl:
    enabled: true
    client-auth: need
    key-store: classpath:certs/payment-service.p12
    trust-store: classpath:certs/internal-ca.p12
# En Kubernetes: Istio/Linkerd gestiona mTLS automáticamente (service mesh)
```

**Token propagation:**
```java
@Bean
public RequestInterceptor jwtPropagationInterceptor() {
    return requestTemplate -> {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            requestTemplate.header("Authorization", "Bearer " + jwtAuth.getToken().getTokenValue());
        }
    };
}
```

---

## Pregunta 20 — Riesgos de seguridad en APIs REST bancarias

| Riesgo | Mitigación |
|---|---|
| **IDOR** | Validar que el `accountId` del path pertenece al usuario del JWT |
| **Replay attacks** | `nonce` + timestamp + ventana temporal ±5min. Idempotency-Key con TTL |
| **SQL/NoSQL Injection** | JPA con PreparedStatements. Bean Validation |
| **Mass Assignment** | DTOs explícitos. Nunca exponer la entidad directamente |
| **Sensitive data exposure** | Enmascarar IBAN/PAN en logs: `ES12****1234`. TLS 1.3. Cifrado PII en BD |
| **Rate limiting** | API Gateway con límites por cliente/IP |
| **Broken Authentication** | Access token 15min, refresh token 8h. Revocación inmediata en logout |

```java
// Ejemplo: validación de ownership para evitar IDOR
@GetMapping("/v1/accounts/{accountId}/transactions")
public List<TransactionDto> getTransactions(@PathVariable UUID accountId,
                                             @AuthenticationPrincipal Jwt jwt) {
    String userId = jwt.getSubject();
    if (!accountService.belongsToUser(accountId, userId)) {
        throw new AccessDeniedException("Account does not belong to authenticated user");
    }
    return transactionService.findByAccount(accountId);
}
```

---

## Pregunta 21 — SWIFT / SEPA / ISO 20022 / XSD

### ¿Qué es cada cosa?

| Estándar | Qué es |
|---|---|
| **SWIFT** | Red privada entre bancos del mundo. Históricamente usaba MT103, MT202. Ahora migra a ISO 20022 |
| **SEPA** | Sistema de pagos en euros entre 36 países europeos. Usa ISO 20022 desde el principio |
| **ISO 20022** | El **idioma** estándar (no la red). Define los mensajes XML: `pain.001`, `camt.053`, etc. |
| **XSD** | El **contrato** que define la estructura exacta del XML. Si no cumple → el banco rechaza el mensaje |

### Tipos de mensajes ISO 20022:

```
pain.001 → Payment Initiation         (el cliente pide una transferencia)
pain.002 → Payment Status Report      (el banco responde: OK / KO)
pain.008 → Direct Debit Initiation    (cobro domiciliado)
camt.053 → Bank to Customer Statement (extracto de cuenta)
pacs.008 → Customer Credit Transfer   (transferencia entre bancos, el core)
```

### Cómo llega el XML a tu sistema — 4 canales:

```
ERP corporativo (SAP)     → SFTP (fichero batch nocturno)
App fintech / moderna     → REST API con Content-Type: application/xml
Sistema legacy del banco  → IBM MQ / ActiveMQ
Transferencia internacional→ SWIFT Alliance Gateway (infraestructura del banco)
```

```java
// SFTP: job que escanea una carpeta cada 60 segundos
@Scheduled(fixedDelay = 60_000)
public void pollSftpDirectory() {
    sftpClient.listFiles("/incoming/corp-client-001/").stream()
        .filter(f -> f.getName().endsWith(".xml"))
        .forEach(file -> {
            String xml = sftpClient.downloadAsString(file.getPath());
            InitiationResult result = orchestrator.process(xml);
            sftpClient.move(file.getPath(),
                result.isAccepted() ? "/processed/" : "/errors/" + file.getName());
        });
}

// REST API: controller que acepta XML en el body
@PostMapping(consumes = MediaType.APPLICATION_XML_VALUE,
             produces = MediaType.APPLICATION_JSON_VALUE)
public ResponseEntity<InitiationResult> initiate(@RequestBody String xmlBody) {
    InitiationResult result = orchestrator.process(xmlBody);
    return result.isAccepted()
        ? ResponseEntity.accepted().body(result)   // 202 Accepted (se encola en Kafka)
        : ResponseEntity.badRequest().body(result);
}
```

### El flujo completo de procesamiento:

```
XML recibido (por cualquier canal)
        │
        ▼
1. Validación XSD        ← ¿estructura correcta?
        │
        ▼
2. Validación de negocio ← ¿suma de control cuadra? ¿IBAN válido? ¿fecha no pasada?
        │
        ▼
3. Parsing JAXB          ← XML → objetos Java generados desde el XSD
        │
        ▼
4. Mapeo a dominio       ← Pain001 → PaymentInstruction (modelo interno limpio)
        │
        ▼
5. Publicar en Kafka     ← el resto del sistema solo habla JSON, no sabe de ISO 20022
```

### Validación XSD:

```java
@Service
public class ISO20022MessageValidator {

    private final Map<String, Schema> schemas = new HashMap<>();

    @PostConstruct
    public void loadSchemas() throws SAXException {
        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        schemas.put("pain.001", factory.newSchema(
            new StreamSource(getClass().getResourceAsStream("/xsd/pain.001.001.09.xsd"))));
        // Cargados una sola vez al arrancar — crear un Schema es costoso
    }

    public ValidationResult validate(String xmlMessage, String messageType) {
        List<String> errors = new ArrayList<>();
        try {
            Validator validator = schemas.get(messageType).newValidator();
            validator.setErrorHandler(new ErrorHandler() {
                public void error(SAXParseException e) {
                    errors.add("ERROR line " + e.getLineNumber() + ": " + e.getMessage());
                }
                public void fatalError(SAXParseException e) throws SAXException { throw e; }
                public void warning(SAXParseException e) { }
            });
            validator.validate(new StreamSource(new StringReader(xmlMessage)));
        } catch (Exception e) {
            errors.add(e.getMessage());
        }
        return errors.isEmpty() ? ValidationResult.valid() : ValidationResult.invalid(errors);
    }
}
```

### Validación de reglas de negocio (lo que el XSD NO detecta):

```java
@Service
public class Pain001BusinessValidator {
    public List<String> validate(CustomerCreditTransferInitiationV09 pain001) {
        List<String> errors = new ArrayList<>();

        // Regla 1: NbOfTxs debe coincidir con las transacciones reales
        int declared = Integer.parseInt(pain001.getCstmrCdtTrfInitn().getGrpHdr().getNbOfTxs());
        int actual = pain001.getCstmrCdtTrfInitn().getPmtInf()
            .stream().mapToInt(p -> p.getCdtTrfTxInf().size()).sum();
        if (declared != actual) errors.add("NbOfTxs mismatch: " + declared + " vs " + actual);

        // Regla 2: CtrlSum debe cuadrar con la suma real
        BigDecimal declaredSum = pain001.getCstmrCdtTrfInitn().getGrpHdr().getCtrlSum();
        BigDecimal actualSum = pain001.getCstmrCdtTrfInitn().getPmtInf().stream()
            .flatMap(p -> p.getCdtTrfTxInf().stream())
            .map(tx -> tx.getAmt().getInstdAmt().getValue())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (declaredSum.compareTo(actualSum) != 0)
            errors.add("CtrlSum mismatch: " + declaredSum + " vs " + actualSum);

        // Regla 3: Fecha de ejecución no puede ser pasada
        // Regla 4: IBANs válidos (algoritmo Mod-97)
        return errors;
    }
}
```

### Transformación JAXB (XML → dominio interno):

```java
// Las clases Java se GENERAN automáticamente desde el XSD con el plugin JAXB de Maven
// CustomerCreditTransferInitiationV09, CreditTransferTransaction39, etc.

@Service
public class Pain001Mapper {
    public List<PaymentInstruction> fromISO20022(CustomerCreditTransferInitiationV09 pain001) {
        List<PaymentInstruction> instructions = new ArrayList<>();
        for (PaymentInstruction40 pmtInf : pain001.getPmtInf()) {
            String debtorIban = pmtInf.getDbtrAcct().getId().getIBAN();
            for (CreditTransferTransaction39 tx : pmtInf.getCdtTrfTxInf()) {
                instructions.add(PaymentInstruction.builder()
                    .endToEndId(tx.getPmtId().getEndToEndId())
                    .amount(tx.getAmt().getInstdAmt().getValue())
                    .currency(tx.getAmt().getInstdAmt().getCcy())
                    .debtorIban(debtorIban)
                    .creditorIban(tx.getCdtrAcct().getId().getIBAN())
                    .creditorName(tx.getCdtr().getNm())
                    .concept(tx.getRmtInf().getUstrd())
                    .build());
            }
        }
        return instructions;
    }
}
```

### Códigos de estado ISO 20022 (pain.002) — los pregunta el entrevistador:

| Código | Significado |
|---|---|
| `ACCP` | Accepted |
| `ACSC` | Accepted Settlement Completed |
| `RJCT` | Rejected |
| `PDNG` | Pending |
| `AC01` | IBAN del beneficiario incorrecto |
| `AM04` | Fondos insuficientes |
| `BE01` | Nombre no coincide con el IBAN |
| `FF01` | Formato de fichero inválido |

### Guión para el entrevistador:

> *"ISO 20022 es el estándar de mensajería financiera que usan SWIFT y SEPA. Define mensajes XML como `pain.001` para iniciar transferencias. Cada mensaje tiene un XSD que es su contrato estructural."*

> *"Mi `integration-gateway` tiene tres pasos: validar XSD, validar reglas de negocio, y mapear a mi modelo de dominio interno. El resto de microservicios no conocen ISO 20022 — solo hablan JSON sobre Kafka. Si el estándar cambia de versión, solo toco el integration-gateway."*

> *"El XML puede llegar por SFTP (ERPs corporativos con ficheros batch nocturnos), REST (fintechs modernas), IBM MQ (sistemas legacy) o SWIFT Alliance Gateway (transferencias internacionales). El canal no importa al resto del sistema."*

