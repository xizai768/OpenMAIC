import { cp, mkdir, readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const standalone = path.join(root, '.next', 'standalone');
const nodeProject = path.join(root, 'android', 'host', 'public', 'nodejs');
const standalonePackage = path.join(standalone, 'package.json');
const current = JSON.parse(
  await readFile(path.join(root, 'dist', 'runtime', 'current.json'), 'utf8'),
);
const runtimeBundle = path.join(root, 'dist', 'runtime', current.id);

await mkdir(nodeProject, { recursive: true });
await cp(standalone, nodeProject, {
  recursive: true,
  dereference: true,
  filter: (source) => source !== standalonePackage,
});
await cp(path.join(root, '.next', 'static'), path.join(nodeProject, '.next', 'static'), {
  recursive: true,
});
await cp(path.join(root, 'public'), path.join(nodeProject, 'public'), {
  recursive: true,
});
await cp(runtimeBundle, path.join(nodeProject, 'runtime'), { recursive: true });

const nativeDatabasePackages = path.join(root, 'android', 'host', 'node_modules', '@electric-sql');
await mkdir(path.join(nodeProject, 'node_modules'), { recursive: true });
await cp(nativeDatabasePackages, path.join(nodeProject, 'node_modules', '@electric-sql'), {
  recursive: true,
  dereference: true,
});

console.log('Packaged Next standalone, Runtime bundle, and PGlite dependencies into android/host/public/nodejs');
