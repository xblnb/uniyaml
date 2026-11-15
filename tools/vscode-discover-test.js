// Node-only test for vscode/discover.js (no VS Code needed).
//   node tools/vscode-discover-test.js
const assert = require('assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const discover = require('../vscode/discover');

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'uniyaml-discover-'));
const instance = path.join(tmp, 'instance');
const scripts = path.join(instance, 'config', 'uniyaml', 'scripts');
fs.mkdirSync(scripts, { recursive: true });
fs.mkdirSync(path.join(instance, 'mods'), { recursive: true });

const jar = path.join(instance, 'mods', 'uniyaml-0.1.0.jar');
fs.writeFileSync(jar, 'placeholder');
const file = path.join(scripts, 'example.yaml');
fs.writeFileSync(file, 'recipes: {}\n');

const root = discover.instanceRootFrom(file).replace(/\\/g, '/');
assert.strictEqual(root, instance.replace(/\\/g, '/'), 'instanceRootFrom');

const found = discover.findServerJar({ documentPath: file, home: path.join(tmp, 'nohome') });
assert.strictEqual(path.resolve(found), path.resolve(jar), 'findServerJar');

// 没有 uniyaml 文件路径时不应误报（把 home 指到空目录，避免扫描本机真实 .minecraft）
assert.strictEqual(discover.findServerJar({ home: path.join(tmp, 'nohome') }), '', 'no false positive');

fs.rmSync(tmp, { recursive: true, force: true });
console.log('discover: OK（instanceRootFrom / findServerJar / 无非 UniYAML 误报）');
