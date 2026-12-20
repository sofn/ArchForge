# Tasks: unchecked-modules audit Low cleanups

| # | Scope | Verify | Status |
|---|-------|--------|--------|
| T1 | `archforge-cli` Low fixes | `./gradlew :archforge-cli:spotlessApply :archforge-cli:spotbugsMain :archforge-cli:test` | done |
| T2 | `archforge-meta-designer` Low fixes | `./gradlew :archforge-builtin:archforge-meta-designer:spotlessApply :archforge-builtin:archforge-meta-designer:spotbugsMain :archforge-builtin:archforge-meta-designer:test` | pending |
| T3 | `JsonUtil` / `RedisUtil` / `MetaTableValidator` Low fixes | `./gradlew :archforge-common:archforge-common-base:test :archforge-infrastructure:test :archforge-builtin:archforge-meta-runtime:test` | pending |
| T4 | Full `./gradlew verify`, close-out, `codeplans` sync & push | `./gradlew verify` | pending |
