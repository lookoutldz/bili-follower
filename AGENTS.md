# bili-follower

Local tool for organizing Bilibili followings (grouping and cleanup). Kotlin + Spring Boot backend, Vue 3 frontend, packaged as a single jar.

Design: `docs/superpowers/specs/2026-11-30-bili-follower-design.md`

## Project Declarations

### Breaking changes

- Frontend: allowed
- Backend: allowed
- Database schema: allowed
- Existing data: disposable

## Commands

- Build the single jar (includes frontend): `./gradlew bootJar` → `build/libs/bili-follower.jar`
- Native packages for the current OS (needs the exact JDK in `gradle.properties` `packagingJdkVersion`): `./gradlew packageDist` (version from `build.gradle.kts`, `-PappVersion` overrides) → `build/dist/`; check one with `scripts/smoke-test.sh <launcher>`. CI release: `.github/workflows/release.yml` (tag `v*` matching the project version → draft GitHub Release)
- Backend tests: `./gradlew test -PskipFrontend`
- Frontend tests: `cd frontend && pnpm test`
- Dev mode: `./gradlew bootRun --args='--spring.profiles.active=dev'` and `cd frontend && pnpm dev`
