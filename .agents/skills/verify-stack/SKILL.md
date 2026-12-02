---
name: verify-stack
description: >-
  Procedimiento reproducible para verificar el monorepo HookRelay: compilación
  Maven de event-api y delivery-worker, tests unitarios y de integración con
  Testcontainers y WireMock, validación de docker-compose y build de producción
  de web-dashboard en Angular 19. Activar antes de dar por completada una fase
  o confirmar que un cambio funciona.
---

# Verify Stack — HookRelay

Ejecuta esta secuencia de verificación desde la raíz del repositorio (`hookrelay/`) antes de cerrar cualquier fase o afirmar que los tests y builds pasan.

## 1. Comprobar prerrequisitos del entorno

### Windows (PowerShell)
```powershell
java -version
docker info --format '{{.ServerVersion}}'
node -v
npm.cmd -v
```

### Linux / macOS / CI (Bash)
```bash
java -version
docker info --format '{{.ServerVersion}}'
node -v
npm -v
```

Requisitos mínimos:
- JDK 21 activo (`JAVA_HOME` apuntando al JDK 21 si `mvnw` lo requiere).
- Docker daemon en ejecución (obligatorio para Testcontainers en `*IT.java`).
- Node.js + npm disponibles (obligatorio a partir de la Fase 3 para `web-dashboard`).

## 2. Validar configuración de infraestructura (cuando exista `docker-compose.yml`)

```bash
docker compose config --quiet
```

Debe terminar con código de salida `0`.

## 3. Compilar y ejecutar tests de Backend (`event-api` y `delivery-worker`)

### 3.1 Solo tests unitarios rápidos (`*Test.java`, sin Docker)

Windows (PowerShell):
```powershell
.\mvnw.cmd test
```

Linux / macOS / CI:
```bash
./mvnw test
```

### 3.2 Verificación completa: compilación + unitarios + integración (`*IT.java` con Testcontainers y WireMock)

Windows (PowerShell):
```powershell
.\mvnw.cmd verify
```

Linux / macOS / CI:
```bash
./mvnw verify
```

Para verificar un único módulo durante el desarrollo de una fase:
- Fase 1 (`event-api`): `.\mvnw.cmd -pl event-api verify` (o `./mvnw -pl event-api verify`)
- Fase 2 (`delivery-worker`): `.\mvnw.cmd -pl delivery-worker verify` (o `./mvnw -pl delivery-worker verify`)

## 4. Validar Frontend Angular 19 (`web-dashboard`, a partir de Fase 3)

Windows (PowerShell — usar `npm.cmd` / `npx.cmd` si la ExecutionPolicy bloquea scripts `.ps1`; ejecutar siempre los tests en modo no interactivo):
```powershell
Push-Location web-dashboard
npm.cmd ci --loglevel=error --no-progress
npm.cmd run build --loglevel=error --no-progress
npx.cmd ng test --watch=false --browsers=ChromeHeadless
Pop-Location
```
> Si Karma no autodetecta Chrome en Windows, definir `CHROME_BIN` en la misma invocación (por ejemplo `$env:CHROME_BIN="C:\Program Files\Google\Chrome\Application\chrome.exe"`).

Linux / macOS / CI:
```bash
cd web-dashboard
npm ci --loglevel=error --no-progress
npm run build --loglevel=error --no-progress
npx ng test --watch=false --browsers=ChromeHeadless
```

## 5. Criterios de aceptación de la verificación

1. Todos los comandos aplicables a la fase actual finalizan con **exit code 0**.
2. En el resumen de Maven Surefire/Failsafe: `Failures: 0`, `Errors: 0` y ningún test de integración (`*IT`) omitido por falta de Docker.
3. No hay advertencias de esquema Hibernate (`ddl-auto=validate` pasa contra migraciones reales de Flyway en PostgreSQL).
4. El build de Angular (Fase 3+) compila sin errores de TypeScript ni de bundle.
5. Reportar siempre el resultado exacto (número de tests ejecutados y salida real) antes de declarar una fase completada.
