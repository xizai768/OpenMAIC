import { createRequire } from 'node:module';
import { cp, mkdir, readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { EXTERNAL_PACKAGES } from '../../../scripts/build-runtime.mjs';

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

const nodeModules = path.join(nodeProject, 'node_modules');
await mkdir(nodeModules, { recursive: true });

// esbuild deliberately leaves these Runtime dependencies external. Next's
// standalone tracer cannot see imports inside the separately-built Runtime
// bundle, so they must be copied explicitly into the embedded Node project.
// Keep PGlite on the Android-host versions rather than the root workspace's
// development versions. yaml is installed by the Android host because it is
// a transitive dependency of the app's tooling, not a root direct dependency.
for (const packageName of EXTERNAL_PACKAGES) {
  if (packageName.startsWith('@electric-sql/')) continue;
  const source =
    packageName === 'yaml'
      ? path.join(root, 'android', 'host', 'node_modules', 'yaml')
      : path.join(root, 'node_modules', ...packageName.split('/'));
  const destination = path.join(nodeModules, ...packageName.split('/'));
  await mkdir(path.dirname(destination), { recursive: true });
  await cp(source, destination, { recursive: true, dereference: true });
}

// The host pins Android-compatible PGlite packages separately from the
// workspace. Copy those exact installed versions after the Runtime externals.
const nativeDatabasePackages = path.join(root, 'android', 'host', 'node_modules', '@electric-sql');
await cp(nativeDatabasePackages, path.join(nodeModules, '@electric-sql'), {
  recursive: true,
  dereference: true,
});

// Fail the build rather than shipping an APK with an incomplete Runtime
// dependency tree. This resolves every external package from the actual
// embedded Node project, including packages copied from the host workspace.
const embeddedRequire = createRequire(path.join(nodeProject, 'package.json'));
for (const packageName of EXTERNAL_PACKAGES) {
  embeddedRequire.resolve(packageName);
}

console.log(
  `Packaged Next standalone, Runtime bundle, ${EXTERNAL_PACKAGES.length} external Runtime dependencies, and Android PGlite dependencies into android/host/public/nodejs`,
);

// Keep this packaging path covered by the public APK release workflow.
