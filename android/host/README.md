# OpenMAIC Android host spike

This is the first native Android host milestone, not the complete OpenMAIC port.

It packages Capacitor 9 with Capawesome Node.js 0.4 and verifies that the embedded Node 24 runtime can load the native bridge, keep a loopback HTTP server alive, and report readiness to the WebView. The Node project is copied from `public/nodejs` into the Capacitor web bundle; persistent application data must use `app.datadir()`, never this packaged directory.

## Build

From this directory:

```sh
npm install
npm run build
npx cap add android
npx cap sync android
cd android
./gradlew assembleDebug
```

The repository CI builds this host and publishes a debug APK artifact. A successful build proves packaging and compilation only; device/emulator runtime verification and the full OpenMAIC server integration remain separate gates.

The Node smoke server binds only to `127.0.0.1:43173` and exposes `/health`. The next integration milestone will replace the placeholder entrypoint with the PGlite + OpenMAIC Runtime + Next.js in-process host after native dependency compatibility is established.
