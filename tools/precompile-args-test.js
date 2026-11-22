// Regression test for the editor-side precompile argfile builder.
// Builds a synthetic instance in a temp dir, so it needs no Minecraft install.
const assert = require('assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const pc = require('../vscode/precompile');

const root = fs.mkdtempSync(path.join(os.tmpdir(), 'uniyaml-pre-'));
const version = 'neoforge-21.1.251';
const jars = ['net/neoforged/neoforge/21.1.251/neoforge-21.1.251-universal.jar',
    'org/ow2/asm/asm/9.10.1/asm-9.10.1.jar'];
for (const jar of jars) {
    const full = path.join(root, 'libraries', jar);
    fs.mkdirSync(path.dirname(full), { recursive: true });
    fs.writeFileSync(full, '');
}
const profileFile = path.join(root, 'versions', version, `${version}.json`);
fs.mkdirSync(path.dirname(profileFile), { recursive: true });
fs.writeFileSync(profileFile, JSON.stringify({
    id: version,
    mainClass: 'cpw.mods.bootstraplauncher.BootstrapLauncher',
    libraries: jars.map((jar) => ({ downloads: { artifact: { path: jar } } })),
    arguments: {
        jvm: ['-p', '${library_directory}', '-Dtest.sep=${classpath_separator}'],
        game: ['--launchTarget', 'forgeclient', '--fml.forgeVersion', '21.1.251']
    }
}));

const found = pc.findProfile(root);
assert.ok(found, 'profile should be found');
assert.strictEqual(found.id, version);

const built = pc.buildArgs({ instanceDir: root, profile: found, heapMb: 2048 });
const lines = built.lines;
assert.ok(lines.includes('cpw.mods.bootstraplauncher.BootstrapLauncher'), 'main class');
assert.ok(lines.includes('forgeserver'), 'launch target flipped to forgeserver');
assert.ok(!lines.includes('forgeclient'), 'client target removed');
assert.ok(lines.includes('-Xmx2048m'), 'heap argument');
assert.ok(lines.includes('-Duniyaml.precompile=true'), 'precompile switch');
assert.ok(lines.includes('--nogui'), 'no gui');
assert.ok(lines.some((line) => line.includes('.uniyaml-precompile')), 'isolated universe dir');
assert.ok(lines.includes('precompile'), 'throwaway world name');
assert.strictEqual(lines[0], '-cp');
assert.strictEqual(lines[1].split(path.delimiter).length, jars.length, 'classpath length');

const missing = pc.buildArgs({ instanceDir: path.join(root, 'nope'), profile: found });
assert.ok(Array.isArray(missing.lines));

fs.mkdirSync(path.join(root, 'config', 'uniyaml'), { recursive: true });
fs.writeFileSync(path.join(root, 'config', 'uniyaml', 'last-run.json'), JSON.stringify({
    ok: false,
    entries: [{ kind: 'recipe', id: 'uniyaml:x', file: path.join(root, 'a.yaml'), line: 3, message: 'boom' }]
}));
const report = pc.reportDiagnostics(root);
assert.strictEqual(report.problems.length, 1);
assert.strictEqual(report.problems[0].line, 3);

fs.rmSync(root, { recursive: true, force: true });
console.log('PRECOMPILE-ARGS: OK (' + lines.length + ' argfile lines)');
