# 🐧 Unix / Linux + Git — Lo imprescindible para la entrevista

> [← Volver al índice](./README.md)

---

## 1️⃣ Moverse por el sistema de archivos

```bash
pwd                          # ¿dónde estoy?
ls                           # listar archivos
ls -la                       # con permisos, tamaño y fechas
cd /var/log/banking          # ir a una carpeta
cd ..                        # subir un nivel
cd ~                         # ir a tu carpeta home

cat application.properties   # ver el contenido de un archivo
head -20 application.log     # primeras 20 líneas
tail -20 application.log     # últimas 20 líneas

grep "ERROR" application.log            # buscar texto en un archivo
grep -n "NullPointerException" app.log  # con número de línea
grep -r "PaymentService" /opt/banking/  # buscar en toda una carpeta
grep -i "error" app.log                 # ignorar mayúsculas/minúsculas
```

---

## 2️⃣ Ver logs en tiempo real

```bash
# Ver logs de Spring Boot mientras corren — el más usado en el día a día
tail -f /var/log/payment-service/application.log

# Solo los errores en tiempo real (pipe | encadena comandos)
tail -f application.log | grep "ERROR"

# Errores Y excepciones
tail -f application.log | grep --line-buffered "ERROR\|WARN\|Exception"

# Buscar un pago concreto en los logs
grep "pay_abc123" /var/log/banking/application.log

# Con kubectl si el servicio está en Kubernetes
kubectl logs -f payment-service-abc123 -n banking-prod | grep "ERROR"
```

---

## 3️⃣ Procesos — ps, kill, systemctl

```bash
# ¿Está corriendo mi aplicación?
ps aux | grep java

# Matar un proceso
kill 12345        # señal suave: "por favor termina limpiamente" → úsalo siempre primero
kill -9 12345     # señal forzada: "muere ahora" → último recurso
                  # riesgo: conexiones BD abiertas, ficheros sin guardar

# Gestionar servicios con systemctl (servidores modernos)
systemctl start   payment-service    # arrancar
systemctl stop    payment-service    # parar
systemctl restart payment-service    # reiniciar
systemctl status  payment-service    # ver si está corriendo + últimos logs

# Ver los logs del servicio
journalctl -u payment-service -f                    # en tiempo real
journalctl -u payment-service --since "1 hour ago"  # última hora
```

---

## 4️⃣ Variables de entorno — por qué son clave en Spring Boot

```bash
# Ver variables de entorno
env
echo $DB_PASSWORD

# Definir una variable para la sesión
export DB_URL=jdbc:oracle:thin:@oracle:1521/banking
export DB_PASSWORD=secret123

# Arrancar Spring Boot con variables de entorno
DB_URL=jdbc:oracle:thin:@oracle:1521/banking java -jar payment-service.jar
```

**¿Por qué se usan en microservicios?**

```
❌ Sin variables de entorno:
   datasource.password=supersecreto123  ← hardcodeado en el JAR / en Git → peligro

✅ Con variables de entorno:
   datasource.password=${DB_PASSWORD}   ← Spring Boot lee la variable del sistema
   → La misma imagen Docker funciona en dev y en prod (solo cambian las variables)
   → Las credenciales no están en Git nunca
   → En K8s se gestionan como Secrets
```

```java
// Spring Boot las lee automáticamente:
@Value("${DB_URL}")
private String dbUrl;
// o en application.properties:
// spring.datasource.url=${DB_URL}
```

---

## 5️⃣ curl — probar endpoints desde la terminal

```bash
# GET básico — comprobar que el servicio está vivo
curl http://localhost:8080/actuator/health

# GET con respuesta formateada en JSON
curl -s http://localhost:8080/v1/payments/pay_123 | python3 -m json.tool

# POST — crear un pago
curl -X POST http://localhost:8080/v1/payments \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer eyJhbGci..." \
  -d '{"amount": 500, "currency": "EUR", "debtorIban": "ES91..."}'

# POST con Idempotency-Key (como en banca)
curl -X POST http://localhost:8080/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: a1b2c3d4-uuid" \
  -d '{"amount": 500, "currency": "EUR"}'

# Ver solo el código HTTP de respuesta
curl -o /dev/null -s -w "%{http_code}" http://localhost:8080/actuator/health
# → 200
```

---

## 6️⃣ Git — lo más importante para la entrevista

### Comandos del día a día

```bash
git status                          # ver el estado del repo — siempre el primero
git log --oneline                   # historial de commits compacto
git log --oneline --graph           # historial con árbol de ramas

# Crear rama por ticket (flujo estándar en equipos)
git checkout -b feature/BANK-123-payment-idempotency
git checkout main                   # volver a main

# Guardar cambios
git add .
git add src/main/java/PaymentService.java   # solo un archivo
git commit -m "feat(payments): add idempotency key validation"

# Subir y traer cambios
git push origin feature/BANK-123
git pull --rebase                   # traer cambios + rebase (más limpio)
git fetch origin                    # solo descarga, sin aplicar
```

---

### Merge vs Rebase — pregunta típica de entrevista

```
git merge:   une dos ramas creando un commit de merge
             ✅ preserva la historia real
             ❌ historial más "sucio"

             main:    A──B──────M
                           \   /
             feature:       C─D

git rebase:  recoloca tus commits encima del último de main
             ✅ historial limpio y lineal
             ❌ reescribe la historia → NUNCA en ramas compartidas

             main:    A──B──C──D  ← como si siempre hubiera sido lineal
```

```bash
git rebase main          # actualizar tu feature con los últimos cambios de main
git rebase -i HEAD~3     # rebase interactivo: squash, reword o drop commits
```

---

### Deshacer cosas

```bash
git reset --soft HEAD~1  # deshacer el último commit, CONSERVAR los cambios
git reset --hard HEAD~1  # deshacer el último commit y TIRAR los cambios (¡cuidado!)
git revert abc1234       # revertir un commit ya subido al remoto → forma SEGURA en prod
git stash                # guardar trabajo en progreso sin commitear
git stash pop            # recuperarlo
```

---

### Qué hacer si subes una contraseña por error

```
1. git revert → crea commit que deshace el cambio visible
2. Rotar la credencial INMEDIATAMENTE (asume que está comprometida)
3. Notificar al equipo de seguridad
4. BFG Repo Cleaner para borrarla del historial completo

Regla de oro: credenciales NUNCA en el código → variables de entorno o Vault
```

---

### Conventional Commits — el estándar profesional

```bash
git commit -m "feat(payments): add idempotency key validation"
git commit -m "fix(kafka): handle DLT messages with null payload"
git commit -m "refactor(account): extract balance validation to domain"
git commit -m "test(payment): add integration test for duplicate detection"
git commit -m "chore(deps): upgrade spring-boot to 3.3.0"

# tipos: feat | fix | refactor | test | docs | chore | perf | ci
```

---

## 📌 Qué decirle al entrevistador

> *"En Linux uso `tail -f` con `grep` para ver logs en tiempo real, `systemctl` para gestionar el ciclo de vida de los servicios y `curl` para verificar que los endpoints responden. Para diagnosticar problemas uso `ps aux` para ver procesos y `top` para CPU y memoria. La configuración sensible siempre en variables de entorno, nunca en el repositorio. Con Git trabajo con ramas por ticket, commits descriptivos con Conventional Commits, y rebase para mantener el historial limpio antes de abrir el PR."*
