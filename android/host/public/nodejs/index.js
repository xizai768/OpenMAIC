'use strict';

const http = require('node:http');
const { app, channel } = require('bridge');

const HOST = '127.0.0.1';
const PORT = 43173;
let server;

let currentState = 'starting';
let lastError;

function report(state, extra = {}) {
  currentState = state;
  channel.post('openmaic-node-status', {
    state,
    node: process.version,
    ...(lastError ? { error: lastError } : {}),
    ...extra,
  });
}

channel.on('openmaic-get-status', () => {
  report(currentState, currentState === 'ready'
    ? { host: HOST, port: PORT, healthPath: '/health' }
    : {});
});

report('starting');

server = http.createServer((request, response) => {
  if (request.url === '/health') {
    response.writeHead(200, { 'content-type': 'application/json; charset=utf-8' });
    response.end(JSON.stringify({ ok: true, service: 'openmaic-android-node-host' }));
    return;
  }
  response.writeHead(404, { 'content-type': 'text/plain; charset=utf-8' });
  response.end('Not found');
});

server.on('error', (error) => {
  lastError = { message: error.message, code: error.code };
  report('error', lastError);
});

server.listen(PORT, HOST, () => {
  report('ready', {
    host: HOST,
    port: PORT,
    healthPath: '/health',
    persistentDataDirectoryAvailable: typeof app.datadir() === 'string',
  });
});

app.on('pause', (pauseLock) => {
  // Release the native lifecycle lock; keep the single Node runtime alive.
  pauseLock.release();
});

app.on('resume', () => {
  // The server remains owned by the process across Activity recreation.
});
