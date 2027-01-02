import { readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const manifest = path.join(
  root,
  'android',
  'host',
  'android',
  'app',
  'src',
  'main',
  'AndroidManifest.xml',
);
let xml = await readFile(manifest, 'utf8');
if (/android:usesCleartextTraffic="[^"]*"/.test(xml)) {
  xml = xml.replace(/android:usesCleartextTraffic="[^"]*"/, 'android:usesCleartextTraffic="true"');
} else {
  xml = xml.replace(/<application\b/, '<application android:usesCleartextTraffic="true"');
}
await writeFile(manifest, xml);
console.log('Enabled loopback HTTP navigation for the embedded local OpenMAIC server');

const appGradle = path.join(root, 'android', 'host', 'android', 'app', 'build.gradle');
let gradle = await readFile(appGradle, 'utf8');
const versionCode = Number(process.env.OPENMAIC_VERSION_CODE ?? '1');
if (!Number.isSafeInteger(versionCode) || versionCode < 1) {
  throw new Error(`Invalid OPENMAIC_VERSION_CODE: ${process.env.OPENMAIC_VERSION_CODE}`);
}
if (!/versionCode\\s+\\d+/.test(gradle)) {
  throw new Error('Could not find versionCode in generated Android app/build.gradle');
}
gradle = gradle.replace(/versionCode\\s+\\d+/, `versionCode ${versionCode}`);
gradle = gradle.replace(/versionName\\s+["'][^"']+["']/, `versionName "1.0.${versionCode}"`);
await writeFile(appGradle, gradle);
console.log(`Set Android versionCode=${versionCode}, versionName=1.0.${versionCode}`);
