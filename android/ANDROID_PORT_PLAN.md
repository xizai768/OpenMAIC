# Android port feasibility and implementation plan

Status: investigation in progress. This document records verified constraints; it does not claim that an Android APK is ready.

## Target

Deliver an installable Android APK that runs OpenMAIC on-device without requiring the user to deploy a server. The app must let the user configure their own model provider and API key. The upstream repository remains untouched; all work is isolated to this fork and the `android/experimental-port` branch.

## Verified upstream constraints

- The current project requires Node.js >=24 and pnpm 10.28.0.
- The production application is not a static website. It is a Next.js server plus a separate OpenMAIC Runtime process.
- The standard launcher starts the Runtime and web server as two processes and coordinates their lifetime.
- The Runtime starts background workers and exposes HTTP/SSE endpoints consumed by the Next.js server.
- The default local database is PostgreSQL 16. The optional native PostgreSQL binaries shipped upstream cover macOS, Linux and Windows, but not Android.
- The Runtime and web server share a PostgreSQL database through the normal `pg` client.

## Android runtime direction

The first candidate is Capacitor with an embedded Node.js 24 runtime. The Capawesome Capacitor Node.js plugin currently documents a Node.js 24-based mobile runtime and Android support. This is preferable to the older upstream nodejs-mobile release line.

Important mobile limitation: the embedded Node.js runtime does not support `child_process`, and it can only be started once per app launch. Therefore, invoking the existing launcher unchanged is not viable.

The Android host must instead run a single Node.js process that:
1. Initializes the on-device database.
2. Starts OpenMAIC Runtime in-process.
3. Starts the Next.js request handler in the same process (without the CLI launcher or child processes).
4. Exposes the local HTTP origin to the Android WebView.
5. Handles app pause/resume and orderly shutdown without terminating the embedded Node.js engine.

## Database investigation

PGlite is already present as a development dependency upstream. PGlite Socket implements the PostgreSQL wire protocol and can expose a PGlite database to ordinary PostgreSQL clients. It is a candidate for replacing the native PostgreSQL server on Android.

This is not yet proven compatible with OpenMAIC's production workload. PGlite is fundamentally single-connection and its socket multiplexer explicitly does not guarantee every PostgreSQL usage pattern. Runtime migrations, concurrent workers, transaction behavior, extensions and long-running jobs must be tested before this can be considered supported.

## Build and validation milestones

1. **Native runtime smoke test:** build a minimal Android app embedding Node.js 24 and verify that it can serve a loopback HTTP endpoint on a physical Android device.
2. **Single-process host:** start PGlite, Runtime and Next.js in one process; verify health endpoints and app lifecycle behavior.
3. **Persistence and workload tests:** verify migrations, course CRUD, model settings, generation jobs, SSE streams, uploads and exports with on-device storage.
4. **Provider configuration:** expose a mobile-friendly settings flow and store secrets using Android secure storage; never bake a user's API key into the APK.
5. **APK packaging:** build arm64-v8a first, then add other ABIs if practical; run install and smoke tests on Android.
6. **Release:** publish the verified APK as a GitHub Actions artifact and attach it to a release only after the end-to-end checks pass.

## Non-goals for the first APK

- No external server requirement.
- No hard-coded provider credentials.
- No changes pushed to the upstream THU-MAIC repository.
- No claim of full feature parity until the corresponding mobile tests pass.

## Current status

- Fork access confirmed.
- Dedicated branch created.
- Architecture constraints identified.
- No APK has been built or validated yet.
