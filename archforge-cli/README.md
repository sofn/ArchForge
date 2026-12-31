# archforge-cli

The standalone release jar supports `new` and `module new` outside a source
checkout, with JDK 25. After a release is published, download its `install.sh`
and run `bash install.sh 0.1.0` (optional second argument: installation prefix).
The installer verifies the release SHA256 before replacing an installation.
Add `~/.local/bin` to PATH. Release preparation does not mean these public
downloads already exist. `meta`, code generation, database, build and workspace
commands still need the ArchForge source workspace and its sibling clients.

Developer CLI for the ArchForge workspace. Launch with `./archforge` (bash)
or `archforge.bat` (Windows) at the repo root — the wrapper rebuilds
`archforge-cli.jar` automatically when sources changed and checks JDK ≥ 25.

Global flags: `--verbose` echoes every external command; `-h/--help` and
`-V/--version` (from the jar manifest) work everywhere. Bare command groups
(`db`, `infra`, `skills`) print help and exit 0.

## Commands

```bash
./archforge init --write        # one-time setup: .env secrets + deps + flyway migrate
                                # (no --write = dry-run, nothing is persisted)
./archforge dev                 # infra deps + detached bootRun ×2 + pnpm dev ×2
                                # (pids in run/*.pid, logs in logs/)
./archforge up                  # containerized full stack: deps + migrate + app
                                # (-p dev|allinone|fulljre|jlink|native|staging|prod)
./archforge down [-v]           # kill dev processes + stop containers
                                # (-v also drops named volumes → data loss)
./archforge status              # dev pid liveness + compose ps (infra + stack)
./archforge logs [-f] [name]    # tail logs/*.log; --infra / --stack for containers
./archforge restart             # stop + start the dev stack
./archforge doctor              # check JDK/docker/compose/pnpm/node/ports/repos/.env
./archforge verify [--docker-less] [--json]
                                # every gate via ./gradlew verify --continue; prints what failed,
                                # full output in build/verify.log; exit code = Gradle's
./archforge build [-p tag]      # bootBuildImage backend + docker build frontends
./archforge build --platform linux/arm64 # target platform for every image build
./archforge build --allinone    # single-image build → archforge:allinone
./archforge new <project>       # scaffold a Spring Boot 4 app on the published BOM
                                # (Gradle wrapper + archforge/ + spec/ + AI rules)
./archforge module new <name>   # add archforge-module-<name> inside a project
                                # (auto-included by flat-prefix scan)
./archforge meta export         # DB → project-definition/meta/*.yaml
./archforge meta import         # YAML → DB (dry-run diff; --apply writes + validates)
./archforge meta check          # file ↔ DB drift gate (exit 1 on drift / orphan tables)
                                # (one-shot runs pin arch-forge.meta.source=db)
./archforge meta generate --table <code> [--apply] [--refresh] [--json]
                                # definition YAML → module file plan; --apply writes (offline: no DB, no server)
```

### All-in-one image (`archforge:allinone`)

`build --allinone` stages `docker/allinone/context/` (both bootJars +
ArchForgeAdmin `dist` + ArchForgeWeb `dist`, `dist-server`, `package.json`) then builds one image
running **nginx + server-admin + server-web + web BFF** under s6-overlay.
`up -p allinone` starts it with external postgres/redis
(`docker/docker-compose.allinone.yml`).

Ports: `:80` → C-end web (nginx → Node BFF :3000, `TRUSTED_PROXY_HOPS=1`), `:8088` → admin console
(nginx → SPA; `/api/*` → `server-admin:8080`). Browser never sees `:8081`
— web API calls stay on the same-origin BFF proxy inside the Node server. The separate Web image
builds from ArchForgeWeb's own Dockerfile and is tagged `archforge-web-ui:<profile>`.

### `db` — dev database (postgres container)

```bash
./archforge db init              # postgres up + password sync + flyway migrate
./archforge db migrate --target all # offline module/file preview (DB applied/pending state unknown)
./archforge db migrate --target all --apply # execute module-aware aggregate (alias: update)
./archforge db backup            # pg_dump → backup/db/archforge_<ts>.sql
./archforge db restore <file>    # restore dump into the app db (asks YES, -y skips)
./archforge db shell             # interactive psql
```

User/db names resolve from `DB_USERNAME` / `DB_NAME` (env → .env → `archforge`).

### `infra` — dependency containers only (docker-compose.infra.yml)

```bash
./archforge infra up                     # postgres + redis, waits healthy
./archforge infra up --db-password xxx   # explicit password override
./archforge infra status                 # compose ps
./archforge infra logs [-f]              # container logs
./archforge infra stop                   # pause
./archforge infra down [-v] [-y]         # remove containers (-v: volumes too, asks YES)
./archforge infra clean [-y]             # down -v + delete mounted local files
                                         # (docker/logs*, docker/allinone/context)
```

Password resolution order: `--db-password` > `DB_PASSWORD` env > `.env` >
generated 16-char (written to `.env`, with a WARN). After `up` the resolved
password is synced into the postgres role — named volumes keep the first-init
password otherwise. Non-generated passwords print masked (`abcd…wxyz`).

### `skills` — make `.agents/` visible to a tool

The assets live once, in `.agents/` (skills, reviewer personas, commands). Devin and Codex read them and `AGENTS.md`
natively. For a tool that only reads its own directory:

```bash
./archforge skills tools            # what each tool gets
./archforge skills install claude   # mirror .agents/{skills,agents,commands} into .claude/ (git-ignored)
./archforge skills install cursor   # one rule file: .cursor/rules/archforge.mdc
./archforge skills remove claude    # delete exactly what install wrote
```

Run `install` again after `.agents/` changes. (`skills update` and `skills list` remain as hidden aliases.)

### Misc

```bash
./archforge mcp                   # MCP stdio server (same as root --mcp)
./archforge generate-completion bash|zsh   # shell completion script
./archforge help <command>        # same as <command> --help
```

### MCP tools

`./archforge mcp` (registered for agents in `.mcp.json`) exposes read, verification and bounded preview/apply tools:
`project_info`, `skill_list`, `doctor`, `status`, `verify` (`dockerLess: boolean`), `meta_check`,
`codegen_plan` (`table: string`), `codegen_generate` (`table: string`, `apply?: boolean`, `refresh?: boolean`),
`migration_apply` (`target: "all"`, `apply?: boolean`). Both new tools preview by default; only a literal boolean
`apply: true` writes. Generation uses the existing manifest and preserves manual edits, deleted generated files
and applied migration files. Migration preview reads local files without opening a database and does not claim
which migrations are pending. Explicit application runs `:archforge-server-admin:flywayMigrateAll` (__root first,
then modules with separate history tables), and failures return `isError: true`.

These metadata/codegen/database tools require the ArchForge source repository. The independent CLI's public
source-free commands are `new` and `module new`; installing the CLI jar does not install the designer or Gradle
migration wiring. CLI `meta generate` and `db migrate` now also preview by default; add `--apply` to execute.
Commands that change the environment — `up`, `down`, `db restore`, `skills install` — are deliberately not exposed.

## Notes

- `.env` lives at the repo root and is git-ignored; `docker compose` consumes
  it via `--env-file` automatically.
- After `init`/`infra up`, load the env vars before `bootRun`/`java -jar`
  (see root README Quick start for Linux/Windows syntax).
- `dev` processes write `run/<name>.pid` + `logs/<name>.log`; `down` uses the
  pid files, so ports are actually freed.
- Building: `./gradlew :archforge-cli:shadowJar`.
