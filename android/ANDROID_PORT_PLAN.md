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
- Still unverified: direct import and lifecycle behavior of `startRuntime()` inside the embedded mobile runtime; Next.js custom-server compatibility with this project's runtime integrations; PGlite migration/concurrency compatibility; Android support for all native/transitive dependencies.
- No Android host, APK, or validated mobile build exists yet.

## Primary technical references

- [Capawesome Capacitor Node.js plugin](https://github.com/capawesome-team/capacitor-plugins/tree/main/packages/nodejs): Node.js 24.5.0; Android support; one runtime instance per app launch; no `child_process`; native addons require Android prebuilds; persistent data belongs in `app.datadir()`.
- [PGlite Socket documentation](https://pglite.dev/docs/pglite-socket): PostgreSQL wire-protocol server over Node `net`; concurrent clients are multiplexed over one underlying connection and not all PostgreSQL use cases are guaranteed.
- [Next.js custom server documentation](https://nextjs.org/docs/app/guides/custom-server): programmatic Next.js server startup is supported, but custom servers cannot be combined with `output: 'standalone'`.
