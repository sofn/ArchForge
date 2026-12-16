# CLAUDE.md

## Build Commands

```bash
./gradlew build                    # Full build (compile + spotless + test)
./gradlew :archforge-server-admin:bootRun     # Start Spring Boot (dev profile)
./gradlew spotlessApply            # Auto-fix code formatting
./gradlew spotlessCheck            # Check formatting only
./gradlew test                     # Run all tests
./gradlew :archforge-server-admin:test       # Run specific module tests
./gradlew clean build              # Clean + full build
```

- Requires **Java 25** — `JAVA_HOME` must point to JDK 25 (e.g. Azul Zulu)
- Dev mode requires **Docker** — start the dependencies first with
  `docker compose -f docker/docker-compose.infra.yml up -d` (PostgreSQL + Redis).
  The app never starts containers itself; it just connects to `localhost`.
- Integration tests need Docker too, but manage their own containers via Testcontainers (see Testing).

## Architecture

Multi-module Spring Boot 4 project with DDD + Clean Architecture:

```
ArchForge/
├── archforge-common/archforge-common-base   # Base utilities, enums, encryption, Jackson
├── archforge-common/archforge-common-error  # ErrorCode, exceptions, error manager
├── archforge-common/archforge-common-jpa    # JPA base entities, converters, query helpers
├── archforge-builtin/archforge-admin-user   # User/Role/Menu/Dept domain
├── archforge-builtin/archforge-meta-runtime # Metadata table runtime (model + dynamic CRUD)
├── archforge-builtin/archforge-meta-designer# Metadata table design-time (codegen/DDL, not published)
├── archforge-module-cms                     # CMS bounded context (articles, categories)
├── archforge-module-task                    # Task domain (assembled by default)
├── archforge-infrastructure                 # Auth (sa-token), file, tracing
├── archforge-server-admin                   # Admin API :8080
├── archforge-server-web                     # C-end API :8081
├── archforge-cli                            # Developer CLI (picocli)
├── archforge-starters/                      # cache / lock / redisson / trace / request-log
└── archforge-dependencies                   # Centralized BOM (java-platform)
```

### Key Patterns

- **DDD rich domain model**: entities have business methods + state machines (e.g. `Task.complete()`, `OrderStatus.canTransitionTo()`)
- **Type-safe queries**: Hibernate Static Metamodel (`Entity_` classes) + `SafeExpr`/`AliasExpr` for compile-time field validation; `QueryHelp` + JPA Specifications for dynamic filtering
- **ScopedValue context**: `ScopedValueContext` replaces ThreadLocal for request context propagation (JDK 25)
- **Structured Concurrency**: `StructuredTaskScope` for parallel operations (e.g. ServerMonitorService)
- **Pattern Matching**: switch expressions with type patterns throughout error handling and JSON utils
- **MapStruct**: `@Mapper` interfaces for Entity→DTO conversion (under `server-admin/.../mapper/`)
- **Multi-datasource**: `dynamic-datasource-spring-boot4-starter` with master/slave; one `EntityManagerFactory` bound to the routing datasource (`common.persistence.JpaConfig`), `@DS` routes per method — no `GroupDataSourceProxy`
- **Auth**: sa-token 1.46.0 via `StpAdminUtil` (admin) and `StpWebUtil` (web); `@SaCheckLogin` / `@SaCheckPermission`
- **File storage**: `FileStorageService` interface with Local and S3 implementations
- **Problem Details**: RFC 9457 `ProblemDetail` for error responses
- **Observation API**: Micrometer `Observation` in `RequestLogFilter` for metrics/tracing
- **Stream Gatherers**: `CollectionUtils.partition()` via `Gatherers.windowFixed()`

## Code Style

- **Spotless + Google Java Style** (AOSP 4-space indent) — enforced on build
- **Lombok**: use `@Data`, `@Getter`, `@Setter`, `@Builder`, `@RequiredArgsConstructor`, `@Slf4j`
- **DO NOT use `var`** — always specify explicit types
- **DO NOT import `cn.hutool:hutool-all`** — use JDK, Apache Commons, Guava, or Spring
- **DO NOT use field injection** — use constructor injection via `@RequiredArgsConstructor`
- **JSpecify `@NullMarked`** on packages, `@Nullable` on nullable parameters/returns
- Follow [Alibaba Java Coding Guidelines](https://github.com/alibaba/Alibaba-Java-Coding-Guidelines)

## Configuration

- Config prefix: `arch-forge` — mapped to `ArchForgeProperties` bean
- Profiles: `dev` (default), `test`, `staging`, `prod`
  - `application.yaml`: base config
  - `application-dev.yaml`: local Docker PostgreSQL/Redis/RustFS, script-initialized SQL
  - `application-test.yaml`: Testcontainers + Flyway + seed data
  - `application-staging.yaml`: external services, Flyway
  - `application-prod.yaml`: production hardened, Flyway
- Logging: Log4j2 via `log4j2-spring.xml` with `<SpringProfile>` sections
- Database: PostgreSQL via Flyway migrations (`archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root/` — shared legacy sequence; each module ships `db/migration/<module>/` with its own `flyway_schema_history_<module>` table) and `archforge-builtin/archforge-admin-user/src/main/resources/sql/` seed data

## JDK 25 Features

- `--enable-preview` enabled globally (build.gradle.kts + processAot + processTestAot + bootRun)
- `ScopedValue<RequestContext>` in `ScopedValueContext` (replaces ThreadLocal)
- `StructuredTaskScope.open()` + `fork()` + `join()` for parallel tasks
- `Gatherers.windowFixed()` for stream partitioning
- Pattern matching `switch` with type patterns and `null` cases
- `--enable-native-access=ALL-UNNAMED` for Netty compatibility

## Testing

- **Spock 2.5** (Groovy 5.x) for BDD tests — `src/test/groovy/`
- **JUnit 6** (Jupiter) for unit tests — `src/test/java/`
- **RestClient integration tests** — `RestClientIntegrationTest.java` (15 API tests)
- **Testcontainers** — `AbstractIntegrationTest` (`src/test`) starts PostgreSQL 17 + Redis 7 once per JVM;
  integration tests extend it. RustFS (S3) is **opt-in** via `-Darch-forge.embedded.s3=true`
- Object storage falls back to local files (`arch-forge.file-storage.type=local`), so no S3 container is needed
- Test data: Flyway migrations + `TestDataInitializer` SQL seed data (`src/test`)

## Dependencies

All versions centrally managed in `archforge-dependencies/build.gradle.kts`:
- Spring Boot 4.2.0, Gradle 9.9.3, PostgreSQL 42.7.14
- OpenTelemetry 1.68.0, Flyway 12.11.0, sa-token 1.46.0
- JSpecify 1.0.1, MapStruct 1.6.3, Lombok 1.18.48
- Testcontainers 2.0.5, Spock 2.5, JUnit 6.1.3


