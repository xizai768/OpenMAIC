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
if (!/versionCode\s+\d+/.test(gradle)) {
  throw new Error('Could not find versionCode in generated Android app/build.gradle');
}
gradle = gradle.replace(/versionCode\s+\d+/, `versionCode ${versionCode}`);
gradle = gradle.replace(/versionName\s+["'][^"']+["']/, `versionName "1.0.${versionCode}"`);
await writeFile(appGradle, gradle);
console.log(`Set Android versionCode=${versionCode}, versionName=1.0.${versionCode}`);


// Patch the pinned Capacitor Node.js Android plugin to extract the single
// project archive natively before it resolves index.js. This keeps the full
// project in APK assets without asking Gradle to merge thousands of files.
const nodejsJava = path.join(
  root,
  'android', 'host', 'node_modules', '@capawesome', 'capacitor-nodejs',
  'android', 'src', 'main', 'java', 'io', 'capawesome', 'capacitorjs',
  'plugins', 'nodejs', 'Nodejs.java',
);
let java = await readFile(nodejsJava, 'utf8');
if (!java.includes('OPENMAIC_ARCHIVE_EXTRACTOR')) {
  java = java.replace(
    'import java.util.List;\n',
    'import java.util.List;\nimport java.util.zip.ZipEntry;\nimport java.util.zip.ZipInputStream;\n',
  );
  java = java.replace(
    'copyAssetDirectory(assetManager, projectAssetsPath, projectDir);',
    'copyAssetDirectory(assetManager, projectAssetsPath, projectDir);\n            extractOpenmaicArchive(projectDir);',
  );
  const method = `
    // OPENMAIC_ARCHIVE_EXTRACTOR: safely expand the full Node project from one APK asset.
    private void extractOpenmaicArchive(@NonNull File projectDir) throws Exception {
        File archive = new File(projectDir, "openmaic-node-runtime.zip");
        if (!archive.isFile()) {
            throw new Exception("OpenMAIC Node project archive was not found.");
        }
        File extractedDir = new File(projectDir.getParentFile(), "nodejs-project-extracted");
        deleteRecursively(extractedDir);
        if (!extractedDir.mkdirs()) {
            throw new Exception("Could not create extracted Node project directory.");
        }
        String rootPath = extractedDir.getCanonicalPath() + File.separator;
        try (ZipInputStream input = new ZipInputStream(new java.io.FileInputStream(archive))) {
            ZipEntry entry;
            byte[] buffer = new byte[65536];
            while ((entry = input.getNextEntry()) != null) {
                File output = new File(extractedDir, entry.getName());
                if (!output.getCanonicalPath().startsWith(rootPath)) {
                    throw new Exception("Unsafe path in OpenMAIC Node project archive.");
                }
                if (entry.isDirectory()) {
                    if (!output.isDirectory() && !output.mkdirs()) {
                        throw new Exception("Could not create Node project directory: " + entry.getName());
                    }
                } else {
                    File parent = output.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) {
                        throw new Exception("Could not create Node project parent directory.");
                    }
                    try (FileOutputStream stream = new FileOutputStream(output)) {
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            stream.write(buffer, 0, count);
                        }
                    }
                }
                input.closeEntry();
            }
        }
        deleteRecursively(projectDir);
        if (!extractedDir.renameTo(projectDir)) {
            throw new Exception("Could not activate extracted OpenMAIC Node project.");
        }
    }
`;
  java = java.replace(
    '    @NonNull\n    private File resolveScriptFile',
    method + '\n    @NonNull\n    private File resolveScriptFile',
  );
  if (!java.includes('OPENMAIC_ARCHIVE_EXTRACTOR')) {
    throw new Error('Failed to patch Capacitor Node.js archive extraction.');
  }
  await writeFile(nodejsJava, java);
  console.log('Patched Capacitor Node.js Android bootstrap to safely extract the verified OpenMAIC archive');
} else {
  console.log('Capacitor Node.js archive extraction patch already present');
}
