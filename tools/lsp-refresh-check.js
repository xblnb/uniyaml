// Live LSP check: does the editor pick up a rewritten contracts/ directory
// without a restart?
//
//   node tools/lsp-refresh-check.js
//
// It drives the language server over a real stdin/stdout pipe:
//   1) contracts/ contains a verified create:crushing contract -> a typo field is UY038
//   2) the same file is rewritten in place as unverified (x-verified: false)
//      -> UY038 disappears, but UY020 does not appear (contract exists, just untrusted)
//   3) the file is deleted -> UY020 (type no longer covered)
// Step 2 is the regression: rewriting a file does not change the directory mtime, so a
// dir-mtime-only cache would keep the stale contract until the editor restarts.
// Requires x-lint/lsp-classes (tools/lsp-build.ps1) and .tools/snakeyaml-2.2.jar.
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const classes = path.join(root, 'x-lint', 'lsp-classes');
const snake = path.join(root, '.tools', 'snakeyaml-2.2.jar');
const java = path.join(process.env.JAVA_HOME || '', 'bin', process.platform === 'win32' ? 'java.exe' : 'java');

const work = path.join(root, 'x-lint', 'lsp-refresh');
const contracts = path.join(work, 'config', 'uniyaml', 'contracts');
const scripts = path.join(work, 'config', 'uniyaml', 'scripts');
const scriptFile = path.join(scripts, 'probe.yaml');

const doc = [
    'recipes:',
    '  uniyaml:probe:',
    '    type: create:crushing',
    '    ingredients: [{item: minecraft:iron_ore}]',
    '    results: [{id: create:crushed_raw_iron}]',
    '    bogus_field: 1',
    ''
].join('\n');

function contractFile(verified) {
    return JSON.stringify({
        schema: 'uniyaml/contracts@1',
        minecraft: '1.21.1',
        loader: 'neoforge',
        tier: 'auto',
        contracts: [{
            id: 'create:crushing',
            kind: 'recipe_type',
            mod: 'create',
            fields: [
                { name: 'ingredients', shape: 'array', required: true, confidence: 1.0 },
                { name: 'results', shape: 'array', required: true, confidence: 1.0 },
                { name: 'processing_time', shape: 'number', required: false, confidence: 1.0 }
            ],
            'x-observed-fields': ['ingredients', 'processing_time', 'results', 'type'],
            'x-example': verified
                ? { type: 'create:crushing', ingredients: [], results: [] }
                : undefined,
            'x-notes': verified ? undefined : ['probe gave up on `tag`'],
            'x-verified': verified
        }]
    }, null, 2) + '\n';
}

function reset() {
    fs.rmSync(work, { recursive: true, force: true });
    fs.mkdirSync(contracts, { recursive: true });
    fs.mkdirSync(scripts, { recursive: true });
    fs.writeFileSync(scriptFile, doc, 'utf8');
    fs.writeFileSync(path.join(contracts, 'auto-create-crushing.json'), contractFile(true), 'utf8');
}

const server = spawn(java, ['-Dfile.encoding=UTF-8', '-cp', `${classes};${snake}`, 'com.uniyaml.lsp.LspMain',
    '--root', work], { stdio: ['pipe', 'pipe', 'pipe'] });

let buffer = Buffer.alloc(0);
const queue = [];
const waiters = [];

server.stdout.on('data', (chunk) => {
    buffer = Buffer.concat([buffer, chunk]);
    while (true) {
        const headerEnd = buffer.indexOf('\r\n\r\n');
        if (headerEnd < 0) {
            return;
        }
        const header = buffer.slice(0, headerEnd).toString('utf8');
        const match = /Content-Length:\s*(\d+)/i.exec(header);
        if (!match) {
            buffer = buffer.slice(headerEnd + 4);
            continue;
        }
        const length = Number(match[1]);
        const start = headerEnd + 4;
        if (buffer.length < start + length) {
            return;
        }
        const message = JSON.parse(buffer.slice(start, start + length).toString('utf8'));
        buffer = buffer.slice(start + length);
        if (waiters.length) {
            waiters.shift()(message);
        } else {
            queue.push(message);
        }
    }
});
server.stderr.on('data', (data) => process.stderr.write(data));

function send(message) {
    const body = Buffer.from(JSON.stringify({ jsonrpc: '2.0', ...message }), 'utf8');
    server.stdin.write(`Content-Length: ${body.length}\r\n\r\n`);
    server.stdin.write(body);
}

function next(timeout = 5000) {
    if (queue.length) {
        return Promise.resolve(queue.shift());
    }
    return new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error('timeout waiting for LSP frame')), timeout);
        waiters.push((message) => {
            clearTimeout(timer);
            resolve(message);
        });
    });
}

async function diagnosticsFor(uri) {
    for (let i = 0; i < 10; i++) {
        const message = await next();
        if (message.method === 'textDocument/publishDiagnostics'
                && message.params.uri === uri && message.params.uri) {
            if (message.params.uri === uri) {
                return message.params.diagnostics || [];
            }
        }
    }
    throw new Error('no diagnostics published');
}

const uri = 'file:///' + scriptFile.replace(/\\/g, '/');

(async () => {
    reset();
    let failures = 0;
    const expect = (condition, label, detail = '') => {
        console.log(`  [${condition ? 'OK' : 'FAIL'}]   ${label}${condition ? '' : '  <- ' + detail}`);
        if (!condition) {
            failures++;
        }
    };

    send({ id: 1, method: 'initialize', params: {} });
    await next();

    send({ method: 'textDocument/didOpen', params: { textDocument: { uri, text: doc } } });
    let diagnostics = await diagnosticsFor(uri);
    let codes = diagnostics.map(d => d.code);
    expect(codes.includes('UY038'), 'verified contract: typo field reported (UY038)', codes.join(','));
    expect(!codes.includes('UY020'), 'verified contract: type is covered (no UY020)', codes.join(','));

    // Server-side /uniyaml probe all rewrites contracts/ in place; the editor only sees
    // the notification (a rewrite does not change the directory mtime).
    const crushing = path.join(contracts, 'auto-create-crushing.json');
    fs.writeFileSync(crushing, contractFile(false), 'utf8');
    send({ method: 'workspace/didChangeWatchedFiles', params: { changes: [] } });
    diagnostics = await diagnosticsFor(uri);
    codes = diagnostics.map(d => d.code);
    expect(!codes.includes('UY038'), 'in-place rewrite (unverified): stale UY038 cleared', codes.join(','));
    expect(!codes.includes('UY020'), 'in-place rewrite: contract still present (no UY020)', codes.join(','));

    fs.rmSync(crushing);
    send({ method: 'workspace/didChangeWatchedFiles', params: { changes: [] } });
    diagnostics = await diagnosticsFor(uri);
    codes = diagnostics.map(d => d.code);
    expect(codes.includes('UY020'), 'after contract removal: UY020 appears', codes.join(','));

    send({ id: 2, method: 'shutdown' });
    send({ method: 'exit' });

    console.log(failures === 0 ? 'LSP-REFRESH: OK' : `LSP-REFRESH: FAILED (${failures})`);
    server.kill();
    process.exit(failures === 0 ? 0 : 1);
})().catch((error) => {
    console.error('LSP-REFRESH: FAILED', error.message);
    server.kill();
    process.exit(1);
});
