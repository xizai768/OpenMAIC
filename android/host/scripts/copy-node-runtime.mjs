import { cp, rm } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const source = path.join(root, 'android', 'host', 'public', 'nodejs');
const destination = path.join(root, 'android', 'host', 'dist', 'nodejs');

await rm(destination, { recursive: true, force: true });
await cp(source, destination, { recursive: true, dereference: true });
console.log('Copied the packaged OpenMAIC Node project into the Capacitor web bundle');
