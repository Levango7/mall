---
name: ecommerce-local-recovery
description: Recover this Spring Boot ecommerce workspace after Docker or PostgreSQL stops and run its Maven tests or local jar. Use when ecommerce-pg refuses localhost:5432, Docker Desktop is down, DB_PASSWORD is missing from a new shell, or the user asks to restore, rerun, or smoke-test this project. Do not use for unrelated projects or production deployment.
---

# Ecommerce Local Recovery

Use the project script for the exact recovery sequence instead of manually repeating Docker and Maven commands.

```powershell
$env:DB_PASSWORD = "<local ecommerce password>"
powershell -NoProfile -ExecutionPolicy Bypass -File ".trae\skills\ecommerce-local-recovery\scripts\recover.ps1"
```

Modes:

- Default: start Docker/PostgreSQL if needed, wait for readiness, then run `mvn.cmd test`.
- `-StartApp`: also package the jar, stop a process listening on the selected port, start the app, and wait for the product API.
- `-SkipTests`: skip tests; useful only with `-StartApp` for a packaged smoke test.
- `-DatabaseOnly`: recover PostgreSQL without building or testing.
- `-Port 18080`: override the app port; default `18080` in this script.

Rules:

- Never hardcode or commit the database password. The script reads `DB_PASSWORD` or accepts `-DbPassword`; prefer the environment variable.
- Do not touch unrelated MySQL, Seata, or other project containers. Only start `ecommerce-pg`.
- PowerShell 5 does not support `&&` or `||`; run commands separately and check `$LASTEXITCODE`.
- If Docker Desktop cannot start, inspect Docker logs and report the blocker instead of deleting volumes or recreating the database. The `ecommerce-pg-data` volume contains development data.
- After recovery, report test counts and the app URL. For payment changes, also verify Flyway and mention whether the gateway is `MOCK` or `ALIPAY` from startup logs.
- The script lives in the actual repository root containing `pom.xml`; do not assume the stale `f:\Program Files (x86)\trae_projects\e_business` path exists.
