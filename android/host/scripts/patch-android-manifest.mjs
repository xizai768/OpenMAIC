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
