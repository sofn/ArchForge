# ArchForge Project Standard

> Canonical reference for technology choices, module layout, code conventions, configuration, testing, and deployment across all ArchForge services.

---

## 1. Tech Stack

| Category | Technology | Version | Notes |
|----------|-----------|---------|-------|
| **Language** | Java (Azul Zulu) | 25 | Preview features enabled (`--enable-preview`) |
| **Framework** | Spring Boot | 4.x (currently 4.2.0) | Virtual threads enabled by default |
| **Build** | Gradle (Kotlin DSL) | 9.x (currently 9.9.3) | Configuration cache supported |
| **Database** | PostgreSQL | 17 | All environments; dev connects to `docker/docker-compose.infra.yml`, tests use Testcontainers |
| **Cache** | Redis | 7 | Lettuce client via Spring Data Redis |
| **Migrations** | Flyway | 12.x | `flyway-database-postgresql` dialect |
| **ORM** | Spring Data JPA + Hibernate | (Boot-managed) | `CamelCaseToUnderscores` naming strategy |
| **Multi-Datasource** | dynamic-datasource-spring-boot4-starter | 4.6.x | Master/slave groups, `@DS` annotation |
| **DTO Mapping** | MapStruct | 1.6.x | Compile-time code generation |
| **Null Safety** | JSpecify | 1.0.x | `@NullMarked` on every package |
| **API Docs** | SpringDoc OpenAPI | 3.2.x (3.2.0 — 3.2.1+ moves Jackson ahead of the Boot BOM) | Swagger UI at `/swagger-ui/index.html` |
| **Auth** | sa-token | 1.46.0 | `StpAdminUtil` / `StpWebUtil`; `@SaCheckLogin` / `@SaCheckPermission` |
| **Observability** | Micrometer + OpenTelemetry | (Boot-aligned) | OTLP export; 100% sampling dev, 10% prod |
| **Logging** | Log4j2 | (Boot-managed) | `log4j2-spring.xml` with `<SpringProfile>` |
| **Object Storage** | AWS S3 SDK | 2.60.3 | `FileStorageService` abstraction (local/s3) |
| **Code Style** | Spotless + Google Java Style (AOSP) | Plugin 8.12.x, Eclipse JDT formatter (`config/spotless/eclipse-format.xml`) | 4-space indent, auto-enforced |
| **Testing** | JUnit 6 + Spock 2.5 (Groovy 5.x) | See BOM | Testcontainers for integration |
| **Containerization** | Docker (multi-stage) | — | jlink minimal JRE + Project Leyden CDS/AOT |

### Prohibited Dependencies

- **`cn.hutool:hutool-all`** — Use JDK standard library, Apache Commons, Guava, or Spring utilities instead.
- **Logback** — Excluded globally; use Log4j2.
- **`var` keyword** — Always use explicit types for readability and team consistency.
- **`com.alibaba:easyexcel*`** — Forbidden by Gradle build guard (root `build.gradle.kts`). The project standard Excel I/O library is `org.dhatim:fastexcel` + `fastexcel-reader`. See §3.7 Excel I/O.
- **`org.apache.poi:*` (direct use)** — Pulled in only as a FastExcel transitive when strictly needed. Application code should use `FastExcelUtil` (in `common-base`) rather than POI APIs.

---

## 2. Module Structure

```
ArchForge/
├── archforge-dependencies/        # Centralized java-platform BOM
│   └── build.gradle.kts           # All third-party version constraints
├── archforge-common/
│   ├── archforge-common-base/     # Shared utilities, base entities, constants
│   ├── archforge-common-error/    # Error codes, exception hierarchy
│   └── archforge-common-jpa/      # JPA base entities, JpaConfig (single EMF)
├── archforge-infrastructure/      # Auth (sa-token), filters, file storage
├── archforge-builtin/
│   └── archforge-<builtin-module>/   # e.g. admin-user, meta-runtime, meta-designer
├── archforge-module-*/            # business domains (cms, task, …)
├── archforge-server-admin/        # Admin API :8080
├── archforge-server-web/          # C-end API :8081
├── archforge-cli/
├── docker/
│   ├── fulljre/ jlink/ native/ allinone/   # image variants (Dockerfiles)
│   ├── docker-compose.infra.yml   # dev dependencies: PostgreSQL + Redis
│   ├── docker-compose{,.prod,.staging,.fulljre,.jlink,.native,.allinone}.yml
│   ├── observability/             # Prometheus / Grafana / Jaeger / Alertmanager
│   └── start.sh
├── project-definition/meta/       # Meta-table definitions as YAML (archforge meta export/import)
├── build.gradle.kts               # Root: repositories, Spotless, Java toolchain
├── settings.gradle.kts            # Module includes
└── .agents/                       # AI assets: skills, memory, changes, knowledge
```

### Module Dependency Rules

```
archforge-server-* → archforge-module-* / archforge-builtin/* → archforge-common/{base,error,jpa}
archforge-server-* → archforge-infrastructure → archforge-common/{base,error,jpa}
```

- **`archforge-common-base`**: No Spring dependencies. Pure Java utilities, base classes, constants.
- **`archforge-common-error`**: Error code enums, exception base classes, standard API response wrappers.
- **`archforge-infrastructure/`**: Spring-aware cross-cutting concerns — sa-token, filters, file storage, observability.
- **`archforge-module-<name>/`** (business domains, flat at the repo root) and **`archforge-builtin/<name>/`**
  (platform capabilities): DDD business logic, `api` / `internal` packages. Depend on common-base/jpa. There is no
  `archforge-domain/` directory — see `docs/specs/module-governance.md`.
- **`archforge-server-*`**: Thin web layer — controllers, DTOs, Spring Boot entry point.
- **`archforge-dependencies/`**: `java-platform` BOM. Every other module applies `platform(project(":archforge-dependencies"))`.

### Adding a New Bounded Context

1. Run `./archforge module new <name>` — it creates `archforge-module-<name>/` (api / internal layout) and appends the `include` to `settings.gradle.kts`. Assembling it into server-admin is still manual: the Gradle dependency in `archforge-server-admin/build.gradle.kts` and the package in `Application.scanBasePackages`
2. Put business logic under `api` (published interfaces) and `internal` (implementation). Repositories live in
   `internal.dao`; other modules get what they need through an `api` service method (ADR-0010, ArchUnit ARCH-015)
3. Do not hand-create `domain/<name>` or `archforge-domain/<name>` directories — that layout no longer exists
4. Create Flyway migrations under the module's own `src/main/resources/db/migration/<module>/` (module-local V1..Vn) if the context introduces new tables; shared/platform tables go to common-jpa `db/migration/__root/`

---

## 3. Code Standards

### 3.1 General Rules

- Follow [Alibaba Java Coding Guidelines](https://github.com/alibaba/Alibaba-Java-Coding-Guidelines)
- **Explicit types always** — never use `var`
- Spotless enforces Google Java Style (AOSP, 4-space indent) on every build
- Run `./gradlew spotlessApply` before committing

### 3.2 Lombok Usage

Use Lombok actively to reduce boilerplate:

| Annotation | Usage |
|-----------|-------|
| `@Data` | Value objects, DTOs |
| `@Getter` / `@Setter` | When `@Data` is too broad |
| `@Builder` | Complex object construction |
| `@RequiredArgsConstructor` | Constructor injection (preferred over `@Autowired`) |
| `@Slf4j` | Logging in any class |
| `@ToString(exclude = ...)` | Avoid logging sensitive fields |
| `@EqualsAndHashCode(callSuper = true)` | Entity inheritance |

### 3.3 Dependency Injection

```java
@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    // No @Autowired — constructor injection via Lombok
}
```

### 3.4 Null Safety with JSpecify

Every package must have a `package-info.java`:

```java
@NullMarked
package com.lesofn.archforge.task.api.domain;

import org.jspecify.annotations.NullMarked;
```

Use `@Nullable` explicitly when null is a valid value:

```java
import org.jspecify.annotations.Nullable;

public @Nullable User findByEmail(String email) { ... }
```

### 3.5 JDK 25 Feature Adoption

#### Pattern Matching Switch

```java
// Preferred
return switch (event) {
    case UserCreated uc -> handleCreated(uc);
    case UserDeleted ud -> handleDeleted(ud);
    case null -> throw new IllegalArgumentException("event is null");
    default -> throw new UnsupportedOperationException("Unknown event: " + event);
};
```

#### Records for DTOs

```java
public record CreateUserRequest(
    String username,
    String email,
    @Nullable String phone
) {}
```

#### ScopedValue for Request Context

```java
public static final ScopedValue<RequestContext> CURRENT_REQUEST = ScopedValue.newInstance();

ScopedValue.where(CURRENT_REQUEST, context).run(() -> {
    // context available via CURRENT_REQUEST.get()
});
```

#### StructuredTaskScope for Parallel Operations

```java
try (StructuredTaskScope<Object, Void> scope = StructuredTaskScope.open()) {
    StructuredTaskScope.Subtask<User> userTask = scope.fork(() -> userService.findById(userId));
    StructuredTaskScope.Subtask<List<Order>> ordersTask = scope.fork(() -> orderService.findByUser(userId));
    scope.join();
    return new UserProfile(userTask.get(), ordersTask.get());
}
```

#### Virtual Threads

Virtual threads are enabled globally via configuration:

```yaml
spring:
  threads:
    virtual:
      enabled: true
```

No code changes needed — Spring Boot 4 routes all request handling to virtual threads automatically.

### 3.6 Entity Patterns

Domain entities should contain behavior, not just data:

```java
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    private String username;
    private String email;
    private UserStatus status;

    public static User create(String username, String email) {
        User user = new User();
        user.username = username;
        user.email = email;
        user.status = UserStatus.ACTIVE;
        return user;
    }

    public void deactivate() {
        if (this.status == UserStatus.INACTIVE) {
            throw new UserException(UserErrorCode.USER_ALREADY_INACTIVE);
        }
        this.status = UserStatus.INACTIVE;
    }
}
```

Each module throws its own exception type carrying its own `ErrorCode` enum (`TaskException` + `TaskErrorCode`) — there is no shared `BusinessException`.

### 3.7 Excel I/O

- **Library**: `org.dhatim:fastexcel` (writer) + `org.dhatim:fastexcel-reader` (reader).
- **Forbidden**: `com.alibaba:easyexcel*` is rejected at Gradle resolution time (see root `build.gradle.kts`). Direct use of `org.apache.poi:*` is also discouraged — go through `FastExcelUtil` in `common-base`.
- **Streaming**: FastExcel is streaming by default — large workbooks must not be materialized in memory. Pass an `OutputStream` to `FastExcelUtil.write(out, sheetName, headers, rows)` and stream rows from a `Stream`/`Iterable`.
- **Headers**: Always include a header row; readers should skip it via `FastExcelUtil.readFirstSheet(in)` (skips row 0 by convention).

```java
@GetMapping("/user/export")
public void export(HttpServletResponse response) throws IOException {
    response.setContentType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    response.setHeader("Content-Disposition", "attachment; filename=users.xlsx");
    userExportService.exportTo(response.getOutputStream());
}
```

### 3.8 Scheduling (db-scheduler)

- **Library**: `com.github.kagkarlsson:db-scheduler` via `SchedulerConfig` in `server-admin`. Not Quartz — the Quartz JDBC store (`qrtz_*`, `sys_quartz_job`, `V4__quartz_schema.sql`, `QuartzReflectionJob`) was removed in `V23__replace_quartz_with_db_scheduler.sql`.
- **Tables**: `scheduled_tasks` (db-scheduler runtime, optimistic-lock clustering) + ArchForge metadata `sys_scheduled_job` / audit `sys_job_log`. All three live on the primary (`master`) PostgreSQL database so one transaction can touch metadata and runtime rows.
- **Reflective dispatch pattern**: a single handler — `ReflectionJobHandler` — reads `beanName` / `methodName` / `methodParams` from `JobInvocationData`, resolves the Spring bean via `ApplicationContext`, invokes the method by reflection (arity-matched), and persists a `SysJobLog` row capturing duration and any error. New scheduled tasks therefore require only a metadata row and an allow-listed Spring bean — **no new Job class per task**. Bean names must appear in `arch-forge.scheduler.allowed-job-beans`.
- **Method params**: stored as a JSON array of primitives (`["foo", 42, true]`) for transparency.
- **REST surface** (`server-admin`):
  - `GET /admin/scheduler-job` paged query · `POST /admin/scheduler-job/add` · `PUT /admin/scheduler-job/update/{id}` · `DELETE /admin/scheduler-job/{id}`
  - `POST /admin/scheduler-job/pause/{id}` · `POST /admin/scheduler-job/resume/{id}` · `POST /admin/scheduler-job/run/{id}` (one-shot)
  - `GET /admin/scheduler-job/log` · `POST /admin/scheduler-job/validate-cron`
- **UI**: ArchForgeAdmin → System → Scheduled Jobs (`/system/scheduler-job/index`, `src/api/scheduler.ts`).

```java
@Component("demoSchedulerJob")
@Slf4j
public class DemoSchedulerJobBean {
    public void helloWorld() { log.info("hello @ {}", Instant.now()); }
}
// Persist a SysScheduledJob row { beanName: "demoSchedulerJob", methodName: "helloWorld", cron: "0/30 * * * * ?" }
// → ReflectionJobHandler fires it on a db-scheduler worker thread, no extra Java class needed.
```

### 3.9 Query Pattern (Declarative JPA Filters)

For paged search endpoints, prefer **declarative criteria DTOs** over hand-rolled
`Specification` lambdas.

**Components:**

- **`@Query`** (`com.lesofn.archforge.common.annotation.Query`) — field-level annotation
- **`QueryHelp.getPredicate(root, criteria, cb)`** (`com.lesofn.archforge.common.utils.query.QueryHelp`) — reflection-driven predicate builder
- **Repository** must `extends JpaSpecificationExecutor<T>`

**Quick example:**

```java
// 1. Annotate the criteria DTO
@Data
public class SysUserQueryRequest {
    @Query(blurry = "username,nickname,email") private String blurry;
    @Query(type = Query.Type.INNER_LIKE)       private String username;
    @Query                                      private Integer status;
    @Query(type = Query.Type.BETWEEN)          private List<LocalDateTime> createTime;
    @Query(propName = "id", type = Query.Type.IN, joinName = "dept")
    private Set<Long> deptIds;
}

// 2. Build a Specification from the criteria in the server module's service and hand it to the domain service
Specification<SysUser> spec = (root, q, cb) -> QueryHelp.getPredicate(root, criteria, cb);
Page<SysUser> page = sysUserService.findAll(spec, pageable);
```

**Supported operators (`Query.Type`):**

| Operator | SQL equivalent |
|---|---|
| `EQUAL` | `= value` |
| `NOT_EQUAL` | `<> value` |
| `GREATER_THAN_OR_EQUAL` | `>= value` |
| `LESS_THAN_OR_EQUAL` | `<= value` |
| `GREATER_THAN` | `> value` |
| `LESS_THAN` | `< value` |
| `INNER_LIKE` | `LIKE '%value%'` |
| `LEFT_LIKE` | `LIKE '%value'` |
| `RIGHT_LIKE` | `LIKE 'value%'` |
| `IN` | `IN (collection)` |
| `NOT_IN` | `NOT IN (collection)` |
| `IS_NULL` | `IS NULL` |
| `NOT_NULL` | `IS NOT NULL` |
| `BETWEEN` | `BETWEEN bounds[0] AND bounds[1]` (value must be a `List` of size 2) |
| `FIND_IN_SET` | `FIND_IN_SET(value, column) > 0` |

**Blurry multi-field LIKE:** set `blurry = "fieldA,fieldB"` on a `String` field; the field
value is wrapped as `(fieldA LIKE %v% OR fieldB LIKE %v%)`. The `type` attribute is ignored
when `blurry` is non-empty.

**Joins:** `joinName = "dept"` performs a LEFT JOIN (configurable via `join = Query.Join.INNER`
etc.); nested paths use `>` separator (e.g. `joinName = "dept>parent"`). Joins are cached
per-invocation so repeating the same `joinName` reuses the join.

**Empty values are silently skipped** — `null`, blank `String`, and empty `Collection`/`array`
contribute no predicate. This means a fully-null criteria object returns an unconditional
`AND()` (select all).

**Boundary between layers:** the criteria DTO lives in `server-admin` (transport concern).
`SysUserService.findAll(Specification<SysUser>, Pageable)` accepts a `Specification` so
`archforge-builtin/archforge-admin-user` has no dependency on `server-admin` types. The translation from DTO →
`Specification` happens in the server module (`AdminUserServiceImpl`), which then calls
`SysUserService.findAll(spec, pageable)` — a controller never touches a repository (ARCH-004, ADR-0010).

---

## 4. Configuration Standards

### 4.1 Custom Config Prefix

All application-specific configuration lives under the `arch-forge` prefix:

```yaml
arch-forge:
  name: ArchForge
  version: 1.0.0
  token:
    header: Authorization
    auto-refresh-time: 20
  file-storage:
    type: local          # local | s3
    local-dir: uploads
  sa-token:
    token-name: Authorization
    timeout: 604800
```

### 4.2 Profile Strategy

| Profile | Purpose | Database | Redis | File Storage |
|---------|---------|----------|-------|-------------|
| `dev` (default) | Local development | PostgreSQL from `docker/docker-compose.infra.yml` | Redis from the same compose file | Local filesystem |
| `test` | Automated tests | Testcontainers PostgreSQL + Flyway | Testcontainers Redis | Local filesystem (S3 opt-in: `-Darch-forge.embedded.s3=true`) |
| `staging` | Pre-production | External PostgreSQL | External Redis (`REDIS_PASSWORD` required) | S3-compatible |
| `prod` | Production | External PostgreSQL (master/slave) | External Redis (`REDIS_PASSWORD` required) | S3 |

File layout:

```
archforge-server-<name>/src/main/resources/
├── application.yaml                  # Shared base config (active profile defaults to dev)
├── application-dev.yaml              # Dev: local compose services, 100% trace sampling
├── application-staging.yaml          # Committed; every secret is an environment placeholder
├── application-prod.yaml             # Committed; every secret is an environment placeholder
└── log4j2-spring.xml                 # Single file with <SpringProfile> sections

archforge-server-<name>/src/test/resources/
└── application-test.yaml             # Test profile (Testcontainers + Flyway), never ships in the prod jar
```

- `application-staging.yaml` and `application-prod.yaml` are committed and contain **no** secret values — only
  `${VAR}` placeholders. `DeploymentArtifactsConsistencyTest` checks every placeholder against the compose files.
- Set the active profile via `SPRING_PROFILES_ACTIVE` or `-Dspring.profiles.active=...`.

### 4.3 Secrets Management

- **Never** store secrets in source control.
- Use environment variables for sensitive values: `${DB_PASSWORD}`, sa-token secrets, etc.
- Dev profile may use hardcoded values for local convenience (`archforge init` writes them to `.env`).
- Production uses environment injection from orchestrator (Docker Compose, Kubernetes, etc.).

### 4.4 Datasource Configuration

Multi-datasource via `dynamic-datasource-spring-boot4-starter`:

```yaml
spring:
  datasource:
    dynamic:
      primary: master
      strict: true
      datasource:
        master:
          driver-class-name: org.postgresql.Driver
          url: jdbc:postgresql://${DB_HOST}:5432/archforge
          username: ${DB_USER}
          password: ${DB_PASSWORD}
        slave:
          driver-class-name: org.postgresql.Driver
          url: jdbc:postgresql://${DB_SLAVE_HOST}:5432/archforge
          username: ${DB_USER}
          password: ${DB_PASSWORD}
```

- One `EntityManagerFactory` is bound to the routing datasource (`common.persistence.JpaConfig`); there is no `GroupDataSourceProxy` and no per-module EMF.
- Use `@DS("slave")` on a controller method to read from the replica — only for reads that tolerate replication
  lag (see `WebCmsController.getArticles`). `strict` is `false`, so it falls back to the primary when no `slave`
  is configured.

### 4.5 Logging

Single `log4j2-spring.xml` with Spring profile sections:

- **Dev**: Console appender (colorized), DEBUG level for application packages.
- **Non-dev**: File appender only (rolling, compressed), INFO level. No console output.

---

## 5. Testing Standards

### 5.1 Test Frameworks

| Framework | Purpose | Scope |
|-----------|---------|-------|
| **JUnit 6** (Jupiter 6.x) | Unit tests, assertions | All modules |
| **Spock 2.5** (Groovy 5.x) | BDD-style specs, data-driven tests | All modules |
| **Testcontainers** | Integration tests with real services | Server modules |
| **RestClient** | API integration tests | Server modules |
| **Spring Boot Test** | Context loading, sliced tests | Server / infrastructure |

### 5.2 Test Organization

```
src/test/
├── java/           # JUnit 6 tests, in the package of the class under test
│   └── com/lesofn/archforge/<module>/...
│       ├── FooServiceTest.java            # unit test, no Spring context
│       └── FooIntegrationTest.java        # extends AbstractIntegrationTest, tagged slow by inheritance
└── groovy/         # Spock specifications
    └── com/lesofn/archforge/<module>/.../FooServiceSpec.groovy
src/testFixtures/java/<module>/testing/     # test data builders shared across modules (§5.4)
```

Unit and integration tests are told apart by tag (§5.5), not by sub-package.

### 5.3 Naming Conventions

- JUnit: `<Class>Test.java` (e.g., `UserServiceTest.java`)
- Spock: `<Class>Spec.groovy` (e.g., `UserServiceSpec.groovy`)
- Integration: `<Class>IntegrationTest.java` or `<Class>IT.java`

### 5.4 Test Data Builders

Cross-module test data builders live in `src/testFixtures/java/<module>.testing/` and are
consumed via `testImplementation(testFixtures(project(...)))`:

| Builder | Module | Entity |
|---------|--------|--------|
| `UserTestBuilder` / `RoleTestBuilder` | archforge-admin-user | `SysUser` / `SysRole` |
| `ArticleTestBuilder` | archforge-module-cms | `CmsArticle` |
| `MetaTableTestBuilder` | archforge-meta-runtime | `MetaTable` + `MetaColumn` |
| `ChatSessionTestBuilder` | archforge-server-admin (test) | chat session message maps |

Rules:

- Builders produce **valid-by-default** entities; tests only configure fields they assert on.
- Unique columns (username, slug, tableCode...) get an auto-increment suffix by default.
- Never encode passwords inside builders — pass already-encoded values via
  `withEncodedPassword(...)`.
- New core entities get a builder before their first service test.

### 5.5 Test Tags (@Tag)

| Tag | Meaning | Examples |
|-----|---------|----------|
| `P0` | Security-critical / money-path unit tests | login, permission checks |
| `P1` | Regular business logic tests | CRUD services |
| `contract` | Contract/architecture enforcement | enum contract, permission coverage, ArchUnit |
| `slow` | Container-backed integration tests | @SpringBootTest + Testcontainers |

Filtering from the CLI:

```bash
./gradlew test -Ptags=P0,contract     # only these tags
./gradlew build -PexcludeTags=slow    # skip slow integration tests
```

Every `@SpringBootTest` must be tagged `slow`. New contract tests must be tagged `contract`.

### 5.6 Testcontainers Usage

**Containers belong to the test classpath only.** Production code must never start one.
`org.testcontainers` is declared as `testImplementation` — never `api`, which would ship it
in the production jar and leak it to downstream modules. Starting a container from
`src/main` is a review rejection.

Outside tests, services are **provisioned before the JVM starts**: `dev` and `prod` connect
to externally provided PostgreSQL / Redis (`docker/docker-compose.infra.yml`, or whatever the
environment provides). `application-dev.yaml` points at `localhost:5432` / `localhost:6379`.

For integration tests, extend `AbstractIntegrationTest` (`src/test`). It starts one
PostgreSQL and one Redis container **once per JVM** and publishes them via
`@DynamicPropertySource`, so every test class shares them:

```java
@SpringBootTest(classes = Application.class, webEnvironment = RANDOM_PORT)
class UserRepositoryIntegrationTest extends AbstractIntegrationTest {
    // archforge on PostgreSQL, and Redis, are already wired up
}
```

Do **not** annotate test classes with `@Testcontainers` / `@Container` yourself — that starts
a container per class and multiplies suite time.

Object storage needs no container: `arch-forge.file-storage.type` defaults to `local`, so
tests write to a local directory. To exercise the real S3 path, run with
`-Darch-forge.embedded.s3=true` and `AbstractIntegrationTest` starts RustFS instead.

### 5.7 Gate Rule

**`./gradlew verify` must pass before a change is done** — without Docker,
`./gradlew verify -PexcludeTags=slow`. It runs, across all modules: Spotless, compile with Error Prone + NullAway
(`-Werror`), Checkstyle, ForbiddenAPIs, SpotBugs, every test including the ArchUnit / Modulith contract tests, and
the per-module coverage floors (full suite only, ADR-0014). The per-edit protocol and the anti-bypass rules are in
`AGENTS.md`.

---

## 6. Deployment Standards

### 6.1 Docker Multi-Stage Build (JVM Mode)

The standard production image uses a two-stage Dockerfile:

**Stage 1: Training** (based on `azul/zulu-openjdk:25`)
- Copy the fat JAR (`archforge-server-<name>/build/libs/archforge-server-<name>.jar`)
- Generate Project Leyden CDS/AOT cache (`-XX:AOTMode=record` then `-XX:AOTMode=create`)
- Run `jlink` to produce a minimal JRE with only required modules

**Stage 2: Runtime** (based on `debian:trixie-slim`)
- Copy minimal JRE, JAR, and AOT cache from training stage
- Run as non-root user (`archforge:1001`)
- JVM flags: `UseZGC`, `UseCompactObjectHeaders`, `MaxRAMPercentage=75%`, AOT cache enabled

### 6.2 JVM Runtime Flags

```
-XX:AOTCache=app.aot
-XX:+UseCompactObjectHeaders
-XX:+UseZGC
-XX:MaxRAMPercentage=75.0
-XX:InitialRAMPercentage=50.0
--enable-preview
--enable-native-access=ALL-UNNAMED
-Djava.security.egd=file:/dev/./urandom
```

### 6.3 Docker Compose Stack

```
docker/
├── docker-compose.infra.yml        # dev dependencies only: PostgreSQL + Redis
├── docker-compose.yml              # dev full stack
├── docker-compose.{fulljre,jlink,native,allinone}.yml   # one per image variant
├── docker-compose.{staging,prod}.yml
├── fulljre/ jlink/ native/ allinone/                     # Dockerfiles per variant
├── observability/                  # Prometheus / Grafana / Jaeger / Alertmanager
├── init-db.sql
└── start.sh
```

Full stack includes: PostgreSQL + Redis + Application + Nginx reverse proxy.

### 6.4 Database Migrations

- Flyway manages all schema changes; JPA `ddl-auto` is `validate` everywhere (no `update`).
- Migration files: `V<version>__<description>.sql` (e.g., `V1__create_user_table.sql`)
- Location: shared legacy sequence in
  `archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root/`;
  each module ships `db/migration/<module>/` in its own jar with module-local
  versions and a dedicated `flyway_schema_history_<module>` table. The
  `FlywayConfig` orchestrator runs `__root` first, then modules in name order.
- Wiring: `FlywayConfig` + `FlywayDependencyBeanFactoryPostProcessor` in
  `common.persistence`, gated on `arch-forge.flyway.enabled` (see `docs/specs/flyway.md`).
- CLI: `archforge init` / `db init` / `db update` / `up` run `./gradlew :archforge-server-admin:flywayMigrateAll`
  (`cli.db.FlywayMigration`, which also passes `DB_PASSWORD` / `DB_USERNAME` to Gradle and propagates a failure
  instead of swallowing it). `flywayMigrateAll` mirrors the startup orchestrator: `__root` (default
  `flyway_schema_history`) first, then one `flywayMigrate<Module>` per `archforge-module-*/…/db/migration/<module>/`
  with its own `flyway_schema_history_<module>`. Never flatten these locations into one Flyway run —
  `__root/V1` and `cms/V1` collide.
- Flyway runs automatically on application startup (can be disabled per profile).
- Meta-table **definitions** (not DDL) also have a file form: `archforge meta export`
  writes `project-definition/meta/<tableCode>.yaml` from the DB;
  `archforge meta import` (dry-run by default, `--apply` to write) syncs files → DB
  via a one-shot CLI runner (`MetaTableSyncCliRunner`, gated on
  `arch-forge.meta.sync.*`). YAML contract: `spec/schemas/meta/table.schema.json`;
  exported files carry a `yaml-language-server` schema hint. `removedColumns` is
  the only column-delete mechanism.
- Write authority is `arch-forge.meta.source` (ADR-0007):
  - `db` (default): the DB is the truth.
  - `shadow`: startup diff, WARN only.
  - `file`: the files are the truth. They are materialized at startup, with
    fail-fast and an advisory lock, and designer/import writes are rejected
    with `10415`.

  Physical DDL for a file-defined table still comes from Flyway.
- Runtime reads go through `MetaDefinitionRegistry` (ADR-0008). In `file`
  mode it is pinned in memory after the apply. Tables are addressed by
  `tableCode` (`/admin/meta-table/{tableCode}/**`, `MetaTableCrudService`);
  never expose or hard-code DB ids.

### 6.5 Health Checks

| Endpoint | Purpose |
|----------|---------|
| `/livez`, `/readyz` | Orchestrator probes **on the business port** (`probes.add-additional-paths`); liveness looks at the process only, readiness adds `db` + `redis` |
| `/actuator/health[/liveness\|/readiness]` | Aggregate health and the probe groups |
| `/actuator/prometheus` | Prometheus scrape endpoint |
| `/actuator/metrics`, `/actuator/info` | dev / default profile only |

`dev`/default keep everything on the business port. **`staging` and `prod` move the actuator to a separate
management port** (`MANAGEMENT_SERVER_PORT`, default admin `8089` / web `8091`) and expose only
`health,info,prometheus` there: the port is never published and never proxied by the frontend nginx `/api`,
so `/actuator/prometheus` is unreachable from outside. Orchestrator probes use `/livez` / `/readyz` on
`8080` / `8081`. The admin login-free list (`AdminSaTokenConfig.PUBLIC_PATHS`) contains only real endpoints;
`AdminPublicPathConsistencyTest` fails if a `/admin/auth/**` entry has no controller behind it.

```yaml
management:
  server:
    port: ${MANAGEMENT_SERVER_PORT:8089}   # staging / prod only
  endpoints:
    web:
      exposure:
        include: health,info,prometheus
```

### 6.6 Observability

- **Tracing**: Micrometer Tracing bridge to OpenTelemetry, OTLP exporter to Jaeger. `RequestLogFilter`
  (outermost filter) opens the `archforge.request` observation **scope** and puts `traceId` / `spanId` into MDC,
  so the log pattern `[%X{traceId},%X{requestId}]` correlates every log line with its trace. The observation
  must not be named `http.server.requests` (Spring Boot's own HTTP metric — duplicates double every `sum()` and
  alert ratio) and the raw path is a *high*-cardinality value (trace attribute only, never a metric label).
- **Metrics**: Micrometer with Prometheus scrape endpoint (`/actuator/prometheus`). Prometheus finds the
  admin/web containers by DNS service discovery on the management ports (`docker/observability/prometheus`).
- **Dashboards**: Pre-configured Grafana dashboards for JVM, HTTP, and system metrics.
- **Alerts**: Prometheus alert rules for error rate, latency, JVM heap, CPU, disk, and availability.
- **Sampling**: Configurable via `SAMPLING_PROBABILITY` environment variable (default 1.0 in dev, 0.1 in production Docker Compose).
- **Endpoint**: Configurable via `OTEL_EXPORTER_OTLP_ENDPOINT` environment variable (default `http://localhost:4318/v1/traces`).
- **Request log**: `arch-forge.request-log.mask-fields` entries are **key fragments** (case-insensitive, `_`/`-`
  ignored): any key *containing* one is masked, so `token` covers `accessToken` / `refresh_token`. `staging` and
  `prod` set `include-request-payload` / `include-response-payload` to `false` — bodies carry session tokens and PII.

---

## 7. Dependency Management

### 7.1 BOM Structure

All third-party versions are declared in `archforge-dependencies/build.gradle.kts` as a `java-platform`:

```kotlin
plugins {
    `java-platform`
}

javaPlatform { allowDependencies() }

dependencies {
    constraints {
        api("com.google.guava:guava:33.6.0-jre")
        api("org.mapstruct:mapstruct:1.6.3")
        // ... all versions here
    }
}
```

Every subproject imports both the Spring Boot BOM and the project BOM:

```kotlin
dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.0"))
    implementation(platform(project(":archforge-dependencies")))
}
```

### 7.2 Adding a New Dependency

1. Add the version constraint to `archforge-dependencies/build.gradle.kts`
2. Reference the dependency **without version** in the consuming module's `build.gradle.kts`
3. Never specify versions in individual module build files

---

## 8. Checklist for New Services

- [ ] Module follows the standard structure (`archforge-server-<name>`, `archforge-module-<name>` / `archforge-builtin/<name>`)
- [ ] `settings.gradle.kts` updated with new module includes
- [ ] `archforge-dependencies/build.gradle.kts` updated if new libraries introduced
- [ ] `package-info.java` with `@NullMarked` in every package
- [ ] Spotless configured (inherited from root `build.gradle.kts`)
- [ ] JDK 25 toolchain configured (inherited from root)
- [ ] `application.yaml` uses `arch-forge` prefix for custom config
- [ ] Profile YAML files created (dev at minimum)
- [ ] Secrets use environment variables, not hardcoded values
- [ ] Flyway migrations for all database schema
- [ ] Dev profile connects to the services in `docker/docker-compose.infra.yml` (nothing in `src/main` starts a container)
- [ ] Unit tests (JUnit 6 or Spock) for business logic
- [ ] Integration tests with Testcontainers for repositories
- [ ] API integration tests using RestClient
- [ ] Dockerfile follows the jlink + Leyden CDS pattern
- [ ] `docker-compose.yml` updated with new service
- [ ] Actuator health/metrics endpoints exposed
- [ ] `./gradlew build` passes clean
