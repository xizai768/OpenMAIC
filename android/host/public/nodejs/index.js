'use strict';

const http = require('node:http');
const { app, channel } = require('bridge');

const WEB_HOST = '127.0.0.1';
const webPort = () => Number(process.env.PORT || 3000);
let status = { state: 'starting', node: process.version };

function report(state, extra = {}) {
  status = { state, node: process.version, ...extra };
  channel.post('openmaic-node-status', status);
}

channel.on('openmaic-get-status', () => {
  channel.post('openmaic-node-status', status);
});

app.on('pause', (pauseLock) => {
  // The embedded runtime cannot be stopped or restarted; release the native
  // lifecycle lock and leave the local services alive across Activity changes.
  pauseLock.release();
});

function delay(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function probeWebServer() {
  return new Promise((resolve, reject) => {
    const request = http.get(
      { host: WEB_HOST, port: webPort(), path: '/', timeout: 1500 },
      (response) => {
        response.resume();
        resolve(response.statusCode || 500);
      },
    );
    request.on('timeout', () => request.destroy(new Error('Web server probe timed out')));
    request.on('error', reject);
  });
}

async function waitForWebServer() {
  let lastError;
  for (let attempt = 0; attempt < 120; attempt += 1) {
    try {
      const statusCode = await probeWebServer();
      if (statusCode >= 200 && statusCode < 400) return;
      lastError = new Error('Next.js returned HTTP ' + statusCode);
    } catch (error) {
      lastError = error;
    }
    await delay(500);
  }
  throw new Error('Next.js did not become ready: ' + String(lastError));
}

async function startOpenMAIC() {
  process.env.OPENMAIC_ANDROID_DATA_DIR = app.datadir();
  process.env.NODE_ENV = 'production';
  process.env.NEXT_TELEMETRY_DISABLED = '1';

  report('starting-runtime');
  await import('./runtime/main.mjs');
  report('runtime-ready', {
    runtimeUrl: process.env.OPENMAIC_RUNTIME_URL,
    database: 'PGlite persistent storage',
  });

  // This is the generated Next.js standalone server. It starts in this same
  // embedded Node process; no child_process or external server is used.
  require('./server.js');
  report('starting-web-server');
  await waitForWebServer();

  report('web-ready', { url: 'http://' + WEB_HOST + ':' + webPort() });
  console.info('OPENMAIC_ANDROID_WEB_READY ' + webPort());
}

startOpenMAIC().catch((error) => {
  console.error('[android-host] OpenMAIC startup failed', error);
  report('error', {
    message: error instanceof Error ? error.message : String(error),
    stack: error instanceof Error ? error.stack : undefined,
  });
});
