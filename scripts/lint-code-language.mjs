import { readdirSync, readFileSync } from 'node:fs';
import { extname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const projectRoot = resolve(fileURLToPath(new URL('..', import.meta.url)));
const sourceRoots = [
  'services/core-service/src',
  'services/iot-gateway',
  'apps/web/src',
  'infra/db',
  'scripts',
];
const sourceExtensions = new Set([
  '.java', '.py', '.ts', '.tsx', '.js', '.jsx', '.mjs', '.css', '.sql', '.ps1',
]);
const ignoredDirectories = new Set(['node_modules', 'target', 'dist', 'build', '__pycache__']);
const errors = [];

function scan(directory) {
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    if (entry.isDirectory()) {
      if (!ignoredDirectories.has(entry.name)) scan(join(directory, entry.name));
      continue;
    }
    if (!entry.isFile() || !sourceExtensions.has(extname(entry.name))) continue;
    const path = join(directory, entry.name);
    const lines = readFileSync(path, 'utf8').split(/\r?\n/);
    lines.forEach((line, index) => {
      if (/[^\x00-\x7F]/u.test(line)) {
        errors.push(`${relative(projectRoot, path)}:${index + 1}`);
      }
    });
  }
}

for (const sourceRoot of sourceRoots) scan(join(projectRoot, sourceRoot));
if (errors.length > 0) {
  console.error('Non-ASCII text found in source code:');
  for (const error of errors) console.error(`  ${error}`);
  console.error('Use English in code. Put translated UI text in locale JSON files.');
  process.exitCode = 1;
} else {
  console.log('Code language check passed.');
}
