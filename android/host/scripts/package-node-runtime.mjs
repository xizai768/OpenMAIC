import { cp, mkdir, readFile, readdir, rename, rm } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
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
async function findInstalledPackage(packageName, fromDirectory) {
  // Do not use require.resolve(packageName): some valid ESM packages (notably
  // AWS SDK's nested-clients) intentionally have no "exports" main condition.
  // Walk Node's node_modules lookup locations and inspect package manifests
  // directly, following pnpm's symlinks to the real package directory.
  let directory = fromDirectory;
  while (directory.startsWith(root)) {
    const candidate = path.join(directory, 'node_modules', ...packageName.split('/'));
    try {
      const manifestPath = path.join(candidate, 'package.json');
      const manifest = JSON.parse(await readFile(manifestPath, 'utf8'));
      if (manifest.name === packageName) {
        return await import('node:fs/promises').then(({ realpath }) => realpath(candidate));
      }
    } catch {
      // This lookup location does not contain the requested package.
    }
    const parent = path.dirname(directory);
    if (parent === directory) break;
    directory = parent;
  }
  throw new Error(`Runtime dependency "${packageName}" was not found in node_modules lookup paths from ${fromDirectory}`);
}

const copiedPackages = new Set();

async function copyPackageTree(packageName, source, destination, ancestry = new Set()) {
  const realSource = await import('node:fs/promises').then(({ realpath }) => realpath(source));
  if (ancestry.has(realSource)) return;
  const copyKey = `${realSource}=>${destination}`;
  if (copiedPackages.has(copyKey)) return;
  copiedPackages.add(copyKey);

  const manifest = JSON.parse(await readFile(path.join(realSource, 'package.json'), 'utf8'));
  await mkdir(path.dirname(destination), { recursive: true });
  await cp(source, destination, {
    recursive: true,
    dereference: true,
    force: true,
    filter: (entry) => path.basename(entry) !== 'node_modules',
  });
  const nextAncestry = new Set(ancestry);
  nextAncestry.add(realSource);

  // pnpm stores a package's dependency links beside its real package folder.
  // Copy the complete declared dependency closure into that package's own
  // node_modules so ESM imports made from inside external packages resolve
  // on Android just as they do in the workspace.
  const dependencyNames = new Set([
    ...Object.keys(manifest.dependencies ?? {}),
    ...Object.keys(manifest.optionalDependencies ?? {}),
    ...Object.keys(manifest.peerDependencies ?? {}),
  ]);
  for (const dependencyName of dependencyNames) {
    let dependencySource;
    try {
      dependencySource = await findInstalledPackage(dependencyName, realSource);
    } catch (error) {
      if (manifest.optionalDependencies?.[dependencyName] || manifest.peerDependenciesMeta?.[dependencyName]?.optional) continue;
      throw error;
    }
    const dependencyDestination = path.join(destination, 'node_modules', ...dependencyName.split('/'));
    await copyPackageTree(dependencyName, dependencySource, dependencyDestination, nextAncestry);
  }
}

// esbuild leaves Runtime externals outside the bundle. Next's standalone
// tracer cannot see imports made by that separately-built bundle. Copy each
// external and its full declared dependency/peer dependency closure.
for (const packageName of EXTERNAL_PACKAGES) {
  if (packageName.startsWith('@electric-sql/')) continue;
  const source =
    packageName === 'yaml'
      ? path.join(root, 'android', 'host', 'node_modules', 'yaml')
      : path.join(root, 'node_modules', ...packageName.split('/'));
  const destination = path.join(nodeModules, ...packageName.split('/'));
  await copyPackageTree(packageName, source, destination);
}

// The host pins Android-compatible PGlite packages separately from the
// workspace. Copy those exact installed versions after the Runtime externals.
const nativeDatabasePackages = path.join(root, 'android', 'host', 'node_modules', '@electric-sql');
await cp(nativeDatabasePackages, path.join(nodeModules, '@electric-sql'), {
  recursive: true,
  dereference: true,
});

// Fail the build rather than shipping an APK with an incomplete Runtime
// dependency tree. Check the package manifests directly: some valid ESM-only
// dependencies intentionally do not expose a CommonJS "require" condition.
for (const packageName of EXTERNAL_PACKAGES) {
  const packageDirectory = path.join(nodeModules, ...packageName.split('/'));
  await readFile(path.join(packageDirectory, 'package.json'), 'utf8');
}

// Regression guard for the two nested ESM imports reported on real devices.
// These must resolve from pi-agent-core itself, not merely exist at app root.
const piAgentCore = path.join(nodeModules, '@earendil-works', 'pi-agent-core');
for (const nestedDependency of ['ignore', 'yaml']) {
  await readFile(path.join(piAgentCore, 'node_modules', ...nestedDependency.split('/'), 'package.json'), 'utf8');
}

console.log(
  `Packaged Next standalone, Runtime bundle, ${EXTERNAL_PACKAGES.length} external Runtime dependencies, and Android PGlite dependencies into android/host/public/nodejs`,
);

// Keep this packaging path covered by the public APK release workflow.


// Android Gradle's asset merger runs out of heap when it walks the complete
// dependency tree. Keep the complete project, but ship it as one ZIP asset.
// The Node.js plugin's Android bootstrap extracts this archive before launch.
const archive = path.join(root, 'android', 'host', 'openmaic-node-runtime.zip');
await rm(archive, { force: true });
const zip = spawnSync('zip', ['-qr', archive, '.'], { cwd: nodeProject, encoding: 'utf8' });
if (zip.status !== 0) {
  throw new Error('Could not archive the complete Node.js project: ' + (zip.stderr || zip.error?.message));
}
const verify = spawnSync('unzip', ['-tq', archive], { encoding: 'utf8' });
if (verify.status !== 0) {
  throw new Error('Node.js project archive failed integrity verification: ' + verify.stderr);
}
const entries = (verify.stdout || '').length;
const children = await readdir(nodeProject);
for (const child of children) {
  await rm(path.join(nodeProject, child), { recursive: true, force: true });
}
await rename(archive, path.join(nodeProject, 'openmaic-node-runtime.zip'));
console.log('Archived the complete Node.js project as one verified Android asset; archive listing bytes=' + entries);
