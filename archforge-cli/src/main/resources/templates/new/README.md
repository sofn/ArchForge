# %NAME%

Spring Boot 4 application scaffolded by `archforge new`.

## Quickstart

```bash
./gradlew build
./gradlew bootRun
```

## Structure

| Path | Purpose |
|---|---|
| `src/main/java` | application code |
| `archforge-module-*/` | business modules (`archforge module new <name>`) |
| `archforge/` | Project Definition — file-first metadata |
| `spec/` | API contract |

Platform artifacts resolve from Maven Central; no local Maven installation is required. For an explicitly prepared release repository or private mirror, pass `-ParchforgeRepository=<URL>`. The application exposes `/readyz` for startup verification. `archforge module new` adds a module to the Gradle build; add its application dependency when introducing runtime components.
