# Android port feasibility and implementation plan

Status: architecture investigation. No APK has been built or validated. This plan is deliberately explicit about the blockers rather than promising full parity prematurely.

## Target

Deliver an installable Android APK that runs OpenMAIC locally, without asking the user to deploy a server or type Termux commands. The user supplies their own model provider and API key. All work stays on this fork and the `android/experimental-port` branch; the upstream repository is not modified.

## Confirmed upstream architecture

- Current upstream requires Node.js >=24 and pnpm 10.28.0.
- It is a server application, not a static-exportable website: Next.js serves the UI while a separate OpenMAIC Runtime provides application capabilities over HTTP and SSE.
- The normal launcher starts Runtime and Next.js as separate processes and coordinates their shutdown.
- The Runtime starts background workers and uses the standard `pg` PostgreSQL client.
- The local database path provisions PostgreSQL 16 binaries for macOS, Linux and Windows. There is no Android binary in the published platform list.
- The launcher/supervisor path relies on `child_process` and native PostgreSQL executables, so it cannot be used unchanged inside the mobile Node runtime.

## Candidate Android host

The leading candidate is Capacitor plus `@capawesome/capacitor-nodejs`. Its current documentation says it embeds Node.js 24.5.0, supports Android, and can run a Node project packaged under the Capacitor web directory. It also documents important restrictions:

- Node.js can be started only once per app launch.
- `child_process` is unavailable.
- Native addons need Android prebuilds for the target ABI.
- The project data directory must be obtained from the plugin's `bridge` module; packaged project files are not a safe place for persistent user data.

This means Android must use a dedicated single-process host, not `launcher/start.mjs` or `launcher/supervisor.ts`.

### Proposed startup sequence

1. Android launches the embedded Node runtime once.
2. The host obtains a private persistent data directory from the native bridge.
3. It initializes an embedded database and waits for readiness.
4. It starts OpenMAIC Runtime in-process, using the existing `startRuntime()` entry point rather than the process launcher.
5. It starts Next.js in-process and routes requests through a local HTTP server.
6. The Capacitor WebView opens the local origin; the native layer coordinates app foreground/background and graceful service shutdown.

Next.js documents programmatic startup via a custom server. However, its documentation explicitly says custom servers cannot be combined with `output: 'standalone'`. The Android build therefore needs a deliberate Next build configuration for this host rather than reusing the Docker standalone output blindly.

## Database candidate: PGlite Socket

PGlite is already present in the upstream development dependency tree. PGlite Socket implements the PostgreSQL wire protocol using Node's `net` module, which could allow the existing `pg` client to connect without rewriting every database call.

This remains an experiment, not an approved replacement. PGlite uses one underlying connection and multiplexes clients; its own documentation warns that not every PostgreSQL usage pattern is guaranteed to work. We must test:

- all startup migrations and schema features;
- transactions and concurrent requests from Runtime workers;
- connection pooling behavior and long-running generation jobs;
- extensions and SQL features used by the project;
- persistence across Android process death and app upgrades.

If any required SQL feature or concurrency behavior fails, the database strategy must change before proceeding.

## Native dependency audit: release blocker

The dependency audit found a mixed picture:

- `@napi-rs/canvas` has an Android arm64 platform package published. However, the upstream lockfile resolves an older `@napi-rs/canvas` release than the latest Android binary package surfaced in the registry, so the exact matching binary/version pair still needs verification.
- `sharp`'s official prebuilt platform list does not include Android. A separately published `@img/sharp-wasm32` fallback has been discussed as a workaround, but it must be checked against the exact upstream sharp release and exercised through OpenMAIC's image-processing paths before relying on it.
- The Capacitor Node runtime requires Android prebuilds for native addons. A package that only ships Linux/macOS/Windows binaries is a blocker until replaced, provided a compatible Android binary, or isolated behind a supported implementation.

The Android spike must audit every runtime-loaded native module, including transitive dependencies. A successful TypeScript build on a desktop is not evidence that these modules load on Android.

## Milestones and acceptance tests

1. **Embedded runtime smoke test:** build a minimal Capacitor Android app with the Node plugin; verify Node 24.5.0 starts once and serves a loopback HTTP response on a physical arm64 device.
2. **Native module audit:** resolve every server-side native addon for Android arm64; test actual imports at runtime.
3. **Database spike:** start PGlite Socket and connect to it with the exact upstream `pg` version; run migration and concurrency tests.
4. **Single-process host:** start Runtime and Next.js without child processes; verify health/capability endpoints and SSE.
5. **Core product tests:** course create/edit/read, provider settings, generation, file uploads, exports, persistence after force-stop and app restart.
6. **Security and UX:** store user API keys in Android secure storage; never bake keys into the APK; provide clear first-run setup and startup/error states.
7. **APK release:** build arm64-v8a first, install and smoke-test on Android, then publish the verified APK as a GitHub Actions artifact. No release artifact is called complete until these checks pass.

## Explicit non-goals

- No external server requirement.
- No Termux setup or command-line steps for the user.
- No hard-coded provider credentials.
- No changes to the upstream THU-MAIC repository.
- No claim of full feature parity until mobile tests pass.

## Current status

- Fork and write access confirmed.
- Dedicated branch: `android/experimental-port`.
- Architecture investigation documented and refined against the current plugin/PGlite documentation.
- Confirmed that the Runtime has an in-process `startRuntime()` entry point (`runtime/main.ts` delegates to `runtime/start`), which is the most promising integration seam; the normal launcher remains unsuitable because it manages child processes.
- Verified in CI: PGlite Socket with a five-connection `pg.Pool`, independent concurrent transactions, advisory locks and filesystem persistence; all 26 registered application schema migration sets apply and verify idempotently on PGlite 0.3.x using the in-process test adapter. This is schema-layer evidence, not yet proof of the complete app or Android filesystem backend.
- Still unverified: full `getServerPersistenceProvider()` bootstrap on PGlite (a new CI test is now running); direct import and lifecycle behavior of `startRuntime()` inside the embedded mobile runtime; Next.js custom-server compatibility with this project's runtime integrations; Android support for all native/transitive dependencies.
- No Android host, APK, or validated mobile build exists yet.


## Deeper source audit: database and Runtime lifecycle

The source-level inspection confirms that the database is a hard dependency, not an optional feature:

- `lib/server/database-requirement.ts` explicitly refuses startup without `DATABASE_URL`; its comments state there is no browser-storage fallback for courses, chat history, learner progress or generated media.
- `lib/persistence/server-provider.ts` centralizes server persistence behind `getServerPersistenceProvider()`. It creates a normal `pg.Pool`, then provisions a substantial schema set before exposing the runtime, document and asset stores. This is a useful integration seam: it accepts a `PersistencePoolFactory`, so an Android-specific PostgreSQL-wire-compatible pool can potentially be injected without rewriting every store. The current factory contract is typed as `Pool`, however, so a PGlite socket-backed `pg.Pool` still needs a real compatibility test.
- The bootstrap is not one small migration. It calls schema setup for runtime, documents, stage metadata, owner materials, assets, PBL projects/studies, legacy classroom imports, workspace model config, agents, runtime commands, plan-account sign-ins and owner profiles, all under a schema bootstrap lock.
- `lib/server/instrumentation-node.ts` performs fatal boot validation, starts schema checks and monitoring, and coordinates shutdown of workers, open request listeners, event-notify resources and the shared database pool.
- `runtime/start.ts` supports `workers: false`, but that only disables the worker startup inside `startRuntime()`; it does not bypass the broader server instrumentation and database requirements. The ordinary Runtime path also creates a connection file and installs process signal handlers. Those assumptions need an explicit mobile-host adapter rather than being treated as automatically mobile-safe.
- `lib/server/runtime/workers.ts` starts multiple recurring workers (generation, learning lifecycle, recovery, asset collection, checkpoint collection, imports/exports, material cleanup and optional agent/extraction workers). Their timers, filesystem assumptions, native modules and graceful-stop behavior must be individually validated on Android.

### Consequence for the implementation

The best next experiment is now narrower and more concrete than a broad port:

1. Prove that the exact upstream `pg` version can use PGlite Socket through a normal `pg.Pool` against the full upstream schema bootstrap.
2. Run the schema setup and boot checks against a fresh persistent PGlite database, then restart it and verify the data and schema survive.
3. Determine which instrumentation and worker services can safely run in the embedded process, and which require mobile-specific lifecycle handling or must be disabled without removing user-facing functionality.
4. Only after those pass, implement the Capacitor/Node host and package the Next server.

This audit improves confidence in the database adapter seam, but it does **not** yet establish that PGlite is compatible or that the full app can run on Android. No Android host or APK is claimed at this stage.


## Implementation decision: isolate the database adapter before the Android host

The selected first implementation path is **PGlite embedded in the Node process + PGlite Socket on loopback + the existing `pg.Pool` client**. This is preferable to replacing the persistence layer with SQLite: the app currently depends on PostgreSQL semantics across many independently versioned storage packages and application migrations, so a SQLite rewrite would be a much larger compatibility and data-migration project.

The Android database will use PGlite's Node filesystem backend, with its data directory placed under the native bridge's private `app.datadir()`. It must never use the packaged app directory or an in-memory database. The socket will bind only to `127.0.0.1`, use a non-default local port, and disable SSL because PGlite Socket does not implement SSL. The app itself remains the only process that owns the database.

The existing persistence seam accepts a `PersistencePoolFactory`, so the adapter can keep the upstream `pg` query/transaction API. This does **not** prove compatibility: the pool size, prepared statements, migration lock behavior, LISTEN/NOTIFY, advisory locks, concurrent transactions and long-running jobs still need to be tested. The first smoke test used `pg.Pool(max: 1)` and passed. A follow-up test now raises the pool to four clients and deliberately interleaves independent transactions. That is a targeted check of the socket multiplexer, not proof that every PostgreSQL concurrency pattern used by the full app is supported.

### CI spike added

An isolated Node 24 test package now lives at `android/spikes/pglite-pg-compat/`. It pins PGlite `0.6.4`, PGlite Socket `0.3.5` and `pg` `8.16.3`. Important version caveat: the upstream project currently declares PGlite `^0.3.16`; the passing spike uses `0.6.4` because the selected Socket release requires the newer PGlite line. Therefore this proves the wire-protocol path with the test package's versions, not compatibility with the upstream PGlite version. The project does not currently use PGlite in production; it is an upstream development dependency.

- PostgreSQL wire-protocol connection through a real `pg.Pool`;
- parameterized statements;
- transaction commit and rollback;
- closing and reopening PGlite against the same filesystem data directory;
- concurrent independent clients using a four-connection `pg.Pool` with interleaved transactions;
- persistence of committed data and schema after database restart.

The workflow `.github/workflows/android-db-spike.yml` runs this test on pushes to this branch and can also be run manually in GitHub Actions. The test is intentionally isolated from the main workspace so it does not mutate the upstream lockfile or disturb the desktop build.

### Runtime lifecycle decision

The mobile host should start one embedded Node runtime and then, in order: initialize the PGlite data directory; start the loopback PostgreSQL socket; export a mobile-specific `DATABASE_URL`; run the existing Next instrumentation once; start the Runtime with `workers: false` to avoid duplicate worker ownership; and start Next programmatically in the same process. The host must own one coordinated shutdown path that drains HTTP/SSE requests and workers before stopping the socket and closing PGlite.

This remains a design target, not a completed implementation. In particular, Next instrumentation and Runtime both install process-level shutdown behavior, so the host needs an explicit idempotent shutdown coordinator and must not let the embedded process call `process.exit()`.

### Current next gate

The original isolated spike passed, then the test was corrected to use the exact upstream PGlite `0.3.16` plus Socket `0.0.22` pair. CI run #17 passed the wire-protocol, transaction, advisory-lock and filesystem-restart tests on that pair; it also passed all 26 real application migration sets and the full `getServerPersistenceProvider()` bootstrap. The socket multiplexer serializes transaction scopes over PGlite's single backend session: the five-client test proves concurrent callers queue and complete without transaction statement interleaving, not true parallel PostgreSQL sessions. This is an explicit throughput/concurrency constraint. The remaining database risk is whether any live worker/request flow waits on a second database connection while holding an open transaction; such a dependency could stall behind the single-session queue and must be tested in real application flows.

## Primary technical references

- [Capawesome Capacitor Node.js plugin](https://github.com/capawesome-team/capacitor-plugins/tree/main/packages/nodejs): Node.js 24.5.0; Android support; one runtime instance per app launch; no `child_process`; native addons require Android prebuilds; persistent data belongs in `app.datadir()`.
- [PGlite Socket documentation](https://pglite.dev/docs/pglite-socket): PostgreSQL wire-protocol server over Node `net`; concurrent clients are multiplexed over one underlying connection and not all PostgreSQL use cases are guaranteed.
- [Next.js custom server documentation](https://nextjs.org/docs/app/guides/custom-server): programmatic Next.js server startup is supported, but custom servers cannot be combined with `output: 'standalone'`.


## Progress update — 2027-01-01

The database CI gate has advanced beyond the isolated wire-protocol spike:

- GitHub Actions run #13 completed successfully.
- The socket-backed `pg.Pool` test passed with five pool connections, four concurrent client transactions queued and serialized by PGlite's single-session backend, advisory locks, parameter binding, commit/rollback, and filesystem persistence after closing and reopening PGlite.
- The application schema test passed: every migration set in `APP_SCHEMA_STORES` was applied to a fresh PGlite database, verified, then run a second time with no further migrations. The ledger count matched the complete registered migration inventory (26 stores).
- Boundary: this invokes the real migration definitions through the project's migration/bootstrap-lock layer. It does not yet prove every application store's higher-level bootstrap, backfill, and provider initialization.

### Next database gate: full persistence provider

Added `tests/persistence/android-pglite-provider.test.ts`, which invokes the real `getServerPersistenceProvider()` entry point using the PGlite test pool. This exercises the same application-level schema setup used by routes, then checks that runtime and asset stores are constructed and that asset-reference tracking is initialized. The Android database workflow now runs this test after the migration test.

This test is deliberately stricter than the migration-only test. If it fails, use the exact failing SQL/feature to decide whether a narrow compatibility adapter is safe; do not silently skip application initialization.

### Remaining Android implementation gates

1. Full provider bootstrap test on CI.
2. Build a minimal Capacitor Android host with the Capawesome Node plugin and prove Node starts and serves a loopback HTTP response on an ARM64 Android device/emulator.
3. Audit native/transitive dependencies (especially `sharp`, `@napi-rs/canvas`, and optional server packages) against Android ARM64.
4. Implement the mobile host's PGlite filesystem/socket lifecycle and single-process Runtime + Next server startup.
5. Build, install and smoke-test the APK; only then publish an APK artifact.

No APK exists yet. The current progress is a verified database compatibility foundation plus an application-provider integration test now queued in CI, not a usable Android application.


## Progress update — 2027-01-01 (provider and Android host)

### Database gate: passed

GitHub Actions run #14 completed the three database checks successfully:

- The socket-backed PostgreSQL wire-protocol spike passed with a five-client `pg.Pool`, four concurrent independent transactions, advisory locks, parameter binding, rollback/commit and filesystem persistence across a PGlite restart.
- The real application migration suite passed for all 26 entries in `APP_SCHEMA_STORES`; a second boot applied no migrations, confirming idempotence.
- The new `android-pglite-provider.test.ts` passed. It calls the real `getServerPersistenceProvider()` used by application routes, constructs runtime and asset stores, and completes the provider's schema and asset-reference initialization.

This is a significant compatibility result, but it is still a Node-host test. The socket test uses PGlite 0.6.4 with PGlite Socket 0.3.5; the in-process schema/provider tests use the upstream workspace PGlite 0.3.x dependency. The Android app must still validate the actual filesystem backend, native runtime, and long-lived worker behavior.

### Android host spike: added

Added `android/host/` as a separate Capacitor shell so the Next.js monorepo and its existing desktop build remain undisturbed. It currently pins Capacitor 9.2.1 and `@capawesome/capacitor-nodejs` 0.4.0. The Node plugin's published compatibility table maps 0.4.x to Capacitor 9.x; it embeds Node.js 24.5.0, starts once per app launch, and provides the persistent `app.datadir()` location through the `bridge` module.

The placeholder Node entrypoint:

- loads the native `bridge` module;
- starts a minimal HTTP health server on `127.0.0.1:43173`;
- reports readiness to the Capacitor WebView and supports a status query so early startup messages are not lost;
- obtains the native persistent-data directory without storing app data in the replaceable packaged project directory;
- handles pause/resume without attempting to stop or restart the single Node runtime.

The WebView is intentionally a small host diagnostic page. It is not yet the OpenMAIC UI and does not contain the full application server.

### Build automation

Added `.github/workflows/android-host-smoke.yml`. It installs the host dependencies, builds the web shell, generates the native Android project, syncs the Node plugin, assembles a debug APK and uploads it as a short-lived CI artifact. Run #4 is currently in progress. A green build will prove the Android project and Node plugin package compile and package; it will not by itself prove runtime behavior on a phone.

### Next implementation gates

1. Finish the debug APK CI build and fix all Android/Gradle/plugin packaging errors.
2. Add a device/emulator runtime test for the embedded Node bridge and `/health` endpoint.
3. Audit the complete OpenMAIC server dependency graph for Android ARM64 native addons and unsupported Node APIs.
4. Replace the smoke entrypoint with persistent PGlite Socket initialization under `app.datadir()`, then start the real Runtime and Next.js in one Node process with coordinated shutdown.
5. Exercise courses, sessions, generation, files, exports, and app force-stop/restart persistence before calling the APK usable.

No full OpenMAIC APK has been delivered yet. The current artifacts are source code and CI tests; the Android smoke APK is being built to validate the host layer only.


## Database compatibility clarification — exact upstream version and serialization

CI run #17 passed after the isolated socket spike was pinned to PGlite `0.3.16` and PGlite Socket `0.0.22`, matching the upstream PGlite version line. The test logs show the four client transaction bodies completing one after another. PGlite is a single-backend-session database; the socket multiplexer preserves transaction affinity by queueing other clients while one transaction is open. Therefore the result establishes safe serialized use for the tested transaction pattern, not concurrent independent PostgreSQL sessions or linear scaling with pool size.

The next correctness test must look for cross-connection waits inside an open transaction in real OpenMAIC request and worker paths. A transaction that holds the sole PGlite session while awaiting another query from a second pooled client could deadlock. The provider bootstrap test passing does not cover every long-lived worker or generation flow. Keep the pool and socket connection counts bounded, add transaction-acquire/query timeouts where possible, and test course creation, generation, uploads and exports before declaring the database ready for release.
