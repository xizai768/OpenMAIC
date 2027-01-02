import { cp, rename, rm } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const source = path.join(root, 'android', 'host', 'public', 'nodejs');
const destination = path.join(root, 'android', 'host', 'dist', 'nodejs');

await rm(destination, { recursive: true, force: true });

// Both directories live in the same Android host workspace. Move the already
// packaged tree instead of duplicating hundreds of megabytes of Node runtime
// and dependencies. Capacitor consumes dist/ after this step; public/nodejs
// is only an intermediate staging location produced by package-node-runtime.
try {
  await rename(source, destination);
  console.log('Moved the complete OpenMAIC Node project into the Capacitor web bundle without recopying it');
} catch (error) {
  if (error.code !== 'EXDEV') throw error;
  // Keep a safe fallback for runners that mount the workspace paths on
  // different filesystems. The normal GitHub-hosted runner uses one volume.
  await cp(source, destination, { recursive: true, dereference: true });
  console.log('Copied the complete OpenMAIC Node project into the Capacitor web bundle (cross-device fallback)');
}
