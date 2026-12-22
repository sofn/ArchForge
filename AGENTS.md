# AGENTS.md

## Git Commit Rules

- Do NOT append `Co-Authored-By` lines to commit messages.
- A commit that belongs to a change carries the trailer `Change: ../codeplans/ArchForge/changes/<dir>` as the last line of its
  message — it links code to its spec, and `scripts/ai-metrics.py` counts by it.

## Workflow: Plan Before Execute

For every new requirement:

1. **Write a plan first** — create `../codeplans/ArchForge/changes/<date>-<topic>/` with
   `spec.md` + `tasks.md` (templates in `../codeplans/ArchForge/changes/_templates/`; workflow
   in `../codeplans/ArchForge/changes/README.md`)
2. **Classify, then either proceed or wait** — `python3 scripts/change-tier.py --paths <files in tasks.md>`.
   T2: stop and wait for the owner's approval of the spec. T0 / T1: record the tier in `spec.md` and continue
   (see Autonomy Tiers)
3. **Track progress** — update `tasks.md` status after each step
   (pending / in_progress / done)
4. **Verify each step** — per the per-edit verification protocol below
5. **Verify before push** — run `./gradlew :archforge-server-admin:bootRun`
   (or `bootJar` + `java -jar`) to confirm startup
6. **Evidence** — append `execution-log.md` entries with real commands and
   outputs; never claim "passed" without evidence

## Autonomy Tiers

How much human approval a change needs is decided by what it touches — mechanically, from `.github/CODEOWNERS`.

| Tier | The change touches… | Plan | Merge |
|------|---------------------|------|-------|
| **T0** routine | no owned path and no production code: tests, change archives, docs outside `docs/specs` and `docs/adr` | proceed | auto-merge when CI is green |
| **T1** standard | production code (`src/main`) or a module build file, no owned path | proceed | auto-merge when CI is green — CI includes the approved `review.md` |
| **T2** owned | any path with a code owner: the contract (`spec/`), standards and ADRs, AI assets, gate configuration, CI, the root build and the dependency BOM, architecture tests, schema migrations, deployment files, auth and security code | the owner approves the spec **before** any code | the owner reviews the pull request |

Rules for every tier:

- Work on a branch `feature/<topic>` and open a pull request; never push to `main`.
- The tier is what `scripts/change-tier.py` prints, not a judgement call. Run it again before opening the pull
  request (no arguments: it reads the branch's diff) — a change that grew into an owned path has become T2: stop
  and ask, do not split the owned part off to merge the rest first.
- T0 and T1 still follow the whole workflow: spec, tasks, per-edit verification, execution log, independent review,
  archive. Only the wait for approval is gone.
- When in doubt whether something is destructive or irreversible (data, history, deployed systems), it is T2.
- Until branch protection requires code-owner review on `main`, every merge is the owner's.

## Breaking Changes

Before touching meta tables, auth/sessions, deployment configuration, or build dependencies, read the matching
section of [`docs/breaking-changes.md`](docs/breaking-changes.md). A change that breaks callers adds an entry there
in the same PR.

## AI Asset Map

All AI-facing assets live in **`.agents/`** — the single canonical location.
Tool-specific configs are thin pointers only; never maintain two copies.
AI-facing files (AGENTS.md, `.agents/skills|agents|commands|memory|knowledge`): **English only**. A change archive
(`../codeplans/ArchForge/changes/<name>/`) may be written in the requester's language.

| Asset | Path |
|---|---|
| Skills (task-triggered deep knowledge) | `.agents/skills/<name>/` — index: `.agents/skills/index.yaml` |
| Commands (workflow prompts) | `.agents/commands/` — propose/apply/review/test/archive |
| Sub-agent personas | `.agents/agents/` — spec-reviewer, code-quality-reviewer |
| Memory | `.agents/memory/` — `decisions.md`, `preferences.md`, `pitfalls.md` index + `pitfalls/<topic>.md` |
| Topic knowledge | `.agents/knowledge/` — `index.md` one-liner index → `tech-*.md` |
| Change archives | `../codeplans/ArchForge/changes/<name>/` — spec/tasks/test-spec/execution-log/verification |

## Architecture Decisions

Structural decisions (module boundaries, persistence topology, new CI/analysis
gates, cross-module contracts) must be recorded in `docs/adr/` — see
`docs/adr/README.md` for when and how.

## Agent Loop Files

- Do NOT create or keep `.agent-loop/` inside this repository.
- Place agent-loop related files inside the owning `../codeplans/ArchForge/changes/<name>/`
  directory (or a sibling `.agents/` location), never in a top-level
  `.agent-loop/`.

## Static Analysis Layer (auto-enforced)

Five layers run automatically — you never invoke them separately:

- **Error Prone** (2.53.0) hooks into javac: every `compileJava` /
  `compileTestJava` is analyzed for bug patterns. ERROR-severity findings
  fail the compile. See the wiring in the root `build.gradle.kts`
  (`net.ltgt.errorprone` 5.2.0); severity downgrades live there and must
  carry a reason.
- **Checkstyle** (14.5.0) gates style on the semantic side (import
  hygiene, naming, control-flow traps — formatting stays with Spotless).
  `checkstyleMain`/`checkstyleTest` run **before `test`** and as part of
  `check`/`build`. Config: `config/checkstyle/checkstyle.xml`,
  suppressions: `config/checkstyle/checkstyle-suppressions.xml`
  (tests keep snake_case method names by convention).
- **SpotBugs** (4.10.5) scans bytecode after compilation: NP (null deref),
  RV (ignored return values), DL (String locks), resource leaks and more fail
  `spotbugsMain`/`spotbugsTest` (part of `check`). Exclusions live in
  `config/spotbugs/spotbugs-exclude.xml` (main) and `spotbugs-exclude-test.xml`
  (test — mirrors the main ruleset plus test allowances); every entry needs a
  reason. **NullAway** (0.14.4) extends Error Prone with null-safety analysis
  over the jspecify `@NullMarked` base — enforced at ERROR severity on all
  source sets; any nullness violation fails the compile.
- **Forbidden APIs** (3.11) bans by signature: `System.out/err` (cli and test
  sources exempt — MCP stdio / debug prints), `Runtime.exec`, `Thread.sleep`,
  `java.util.Date/Calendar/SimpleDateFormat`, internal JDK APIs. Rules:
  `config/forbiddenapis/forbidden-signatures.txt` (+ test variant).
- **OWASP Dependency Check** (13.0.0) scans the runtime classpath for CVEs
  (transitives included) via `./gradlew dependencyCheckAnalyze` — a dedicated
  CI job keyed by the `OWASP_NVD_API_KEY` secret, with OSS Index as the
  anonymous secondary source. Not wired into `check` (NVD sync is heavy).
- **Spotless** rewrites formatting via `spotlessApply`; `spotlessCheck`
  fails the build on unformatted code.

### Anti-bypass rules (MANDATORY)

The gates above are only as strong as their resistance to being silenced.
Forbidden without an ADR (`docs/adr/`) plus explicit human approval:

- Skipping or deleting failing tests (`@Disabled`, `@Ignore`,
  `spock.lang.Ignore*` — bytecode-banned via `forbiddenApisTest`)
- `git commit --no-verify` / bypassing pre-commit or CI hooks
- Lowering thresholds (coverage floors, checkstyle/spotbugs exclusions,
  error-prone downgrades) or editing `config/*/suppressions`/`excludes`
  to accommodate bad code
- Modifying ArchUnit/architecture rules to fit a violation
- Adding `continue-on-error`, retry-until-green loops, or equivalent
  mechanisms in CI to mask a failure

`spock.lang.PendingFeature` stays legal — it is self-verifying (the build
fails once the feature starts passing). Everything else that converts a
red gate into a green one without fixing the cause is a violation.

## Per-Edit Verification Protocol (MANDATORY for AI agents)

Every code edit must be verified BEFORE moving on — "configured" is not
"working", and a compile alone is not a pass:

1. **After editing main code in module M** (e.g. M = archforge-server-admin):
   `./gradlew :M:compileJava :M:checkstyleMain`
   (compileJava includes Error Prone; checkstyleMain is the style gate)
2. **After editing tests in module M**:
   `./gradlew :M:compileTestJava :M:checkstyleTest`
3. **After behavioral changes**: run the affected tests —
   `./gradlew :M:test --tests '*FooTest*'` (checkstyle gates test automatically).
4. **After bytecode-level edits** (or any doubt): add `spotbugsMain` for the
   module to the targeted command above.
5. **Dependency changes**: `./gradlew dependencyCheckAnalyze` locally (needs
   network; NVD data sync requires the API key in CI) — or rely on the CI job.
6. **Before claiming the task complete**:
   `./gradlew spotlessApply compileJava compileTestJava checkstyleMain checkstyleTest forbiddenApisMain spotbugsMain`
   then the targeted tests. For the full gate including all tests:
   `./gradlew build` — or the single agent-facing entry **`./gradlew verify`**
   (runs every gate across all modules and prints a PASS banner; Docker-less
   environments: `./gradlew verify -PexcludeTags=slow` skips the container-backed
   tests and the coverage floors — CI runs the full suite and enforces both, ADR-0014).
   `./archforge verify --docker-less --json` runs the same gates and reduces the output to a JSON summary
   (failed tasks, failed tests, coverage violations) — use it when a machine reads the result.
7. **Never batch unverified edits** — fix loop violations immediately while
   the context is small; do not park them for a "final pass".

Known sandbox caveat: the full `build`/`verify` needs Docker (Testcontainers). Without Docker,
`./gradlew verify -PexcludeTags=slow` must be green before you claim a task complete; the full
suite and the coverage floors are CI's verdict.

## Verification Checklist

Before claiming work is complete:

- [ ] `./gradlew build` passes (includes spotless + checkstyle + all tests)
- [ ] `./gradlew :archforge-server-admin:bootRun` starts without errors
- [ ] No new Error Prone warnings introduced beyond the pre-existing baseline
- [ ] Plan file updated with final status
- [ ] New L3 (`archforge-builtin/`) modules: the PR description must justify it
  as an organizational capability and link the review outcome
  (`docs/specs/module-governance.md`)

## Build Commands

```bash
./gradlew verify                              # every gate (needs Docker for the container-backed tests)
./gradlew verify -PexcludeTags=slow           # the same without Docker (see the verification protocol)
./gradlew :archforge-server-admin:bootRun     # start the admin API (dev profile)
./gradlew spotlessApply                       # fix formatting
./gradlew generateOpenApi                     # regenerate spec/openapi.yaml after an API change
```

Requires **Java 25** (`JAVA_HOME` must point to a JDK 25). Dev mode needs the dependencies first:
`docker compose -f docker/docker-compose.infra.yml up -d`.

## Code Style

- Spotless (Eclipse formatter, 4-space indent) — enforced on build.
- **No `var`** — always write the type (Checkstyle). **No `cn.hutool`** — use the JDK, Apache Commons, Guava or Spring (Gradle fails the resolution).
- **No field injection** — constructor injection via `@RequiredArgsConstructor` (ARCH-016).
- Every package has a `package-info.java` with JSpecify `@NullMarked`; mark nullable parameters and returns `@Nullable`.
- Lombok for boilerplate (`@Data`, `@Getter`, `@Builder`, `@RequiredArgsConstructor`, `@Slf4j`).
- The full standard, section by section: skill `archforge-project-standard`.

## Project Context

This repository is part of the **ArchForge multi-repository project** (three
independent Git repositories, cloned side by side, no submodules). For the
machine-readable project map, read `repos.yaml` first.

```
archforge/
├── ArchForge/          # backend + contracts (this repo)
│   ├── spec/           # openapi.yaml, enums.yaml, schemas/
│   ├── docs/specs/     # API / naming / error-code / security standards
│   ├── docs/architecture.md
│   └── .agents/        # canonical AI assets (skills, memory, changes, …)
├── ArchForgeWeb/       # C-end web client (React SPA + Node BFF) — consumes server-web :8081
└── ArchForgeAdmin/     # admin client (vue-pure-admin) — consumes server-admin :8080
```

- **This repo owns the contract**: `spec/openapi.yaml` (OpenAPI 3.1) and
  `spec/enums.yaml`. `spec/schemas/` holds JSON Schema 2020-12 definitions.
  The old `ArchForgeSpec` repository is retired — its contents live here now.
- Canonical backend standard:
  `.agents/skills/archforge-project-standard/standard.md`
  (pointer: `docs/specs/backend-standard.md`).
- Cross-repository behavior: read `repos.yaml`, then `docs/architecture.md`
  before changing anything that affects the Web / Admin clients or the contract.
- Do not modify another repository unless explicitly required.
- This repo exposes two applications: `server-admin` (port 8080) and
  `server-web` (port 8081).
- **Do not invent deleted APIs**: `/system/menu` and `/system/role` no longer
  exist (see `repos.yaml` → `contract.deleted_paths`).
- **Contract sync rule**: `spec/openapi.yaml` is a **generated snapshot** —
  never hand-edit it. After backend API changes (paths, parameters,
  request/response schemas, auth) run `./gradlew generateOpenApi` and commit
  the regenerated file in the same change. The task merges live springdoc
  exports from server-admin and server-web; CI regenerates and fails on diff.
- **Module governance**: L4 business domains are flat `archforge-module-*`
  at repo root, **assembled into server-admin by default** — see
  `docs/specs/module-governance.md`. There is exactly **one**
  EntityManagerFactory + one TransactionManager (`common.persistence.JpaConfig`);
  never add a per-module `*DbConfig`, a second EMF, a `GroupDataSourceProxy`,
  or `hibernate.hbm2ddl.auto=update` — schema belongs to Flyway
  (`db/migration/<module>/` inside the module jar).
- **Scheduler is db-scheduler**, not Quartz. HTTP lives at `/admin/scheduler-job`.
  Do not reintroduce `/quartz` or document `sys_quartz_job` / `QuartzReflectionJob`
  as current. See `.agents/skills/archforge-project-standard/standard.md` §3.8.
