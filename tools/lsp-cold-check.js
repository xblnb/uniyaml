// Compare LSP behaviour with and without game-generated snapshots.
//
//   node tools/lsp-cold-check.js
//
// cold = a fresh instance that has never started the game (no registry.json /
//        recipes.json / contracts / universe.json / names.*.json)
// warm = the same script, but with the snapshots from runs/server
//
// Prints a table of what still works, what silently disappears, and what
// degrades. Requires x-lint/lsp-classes (tools/lsp-build.ps1).
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const classes = path.join(root, 'x-lint', 'lsp-classes');
const snake = path.join(root, '.tools', 'snakeyaml-2.2.jar');
const java = path.join(process.env.JAVA_HOME || '', 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
const warmSource = path.join(root, 'runs', 'server', 'config', 'uniyaml');

// Line 6 = the empty value after `item:`; cursor sits at the end of that line.
const doc = [
    'recipes:',
    '  uniyaml:probe:',
    '    type: create:crushing',
    '    ingredients: [{item: minecraft:not_a_real_item}]',
    '    results: [{id: create:crushed_raw_iron, count: 1}]',
    '    bogus_field: 1',
    '  uniyaml:item_probe:',
    '    type: minecraft:crafting_shapeless',
    '    ingredients: [minecraft:stone]',
    '    result:',
    '      item: ',
    '      count: 1',
    ''
].join('\n');

function prepare(kind) {
    const work = path.join(root, 'x-lint', 'lsp-' + kind);
    fs.rmSync(work, { recursive: true, force: true });
    const scripts = path.join(work, 'config', 'uniyaml', 'scripts');
    fs.mkdirSync(scripts, { recursive: true });
    const file = path.join(scripts, 'probe.yaml');
    fs.writeFileSync(file, doc, 'utf8');
    // cold：什么都不放；scan：只放零启动扫描的产物；warm：放运行过游戏的完整快照
    const scanSource = path.join(root, 'x-lint', 'scan-out');
    if (kind === 'scan' || kind === 'warm') {
        const target = path.join(work, 'config', 'uniyaml');
        const from = kind === 'scan' ? scanSource : warmSource;
        const names = kind === 'scan'
            ? ['registry.json', 'universe.json', 'names.en_us.json', 'names.zh_cn.json']
            : ['registry.json', 'recipes.json', 'universe.json', 'names.en_us.json', 'client.json'];
        for (const name of names) {
            const source = path.join(from, name);
            if (fs.existsSync(source)) {
                fs.copyFileSync(source, path.join(target, name));
            }
        }
        if (kind === 'warm') {
            const contracts = path.join(warmSource, 'contracts');
            if (fs.existsSync(contracts)) {
                fs.cpSync(contracts, path.join(target, 'contracts'), { recursive: true });
            }
        }
    }
    return { work, file };
}

function session({ work, file }) {
    return new Promise((resolve, reject) => {
        const uri = 'file:///' + file.replace(/\\/g, '/');
        const server = spawn(java, ['-Dfile.encoding=UTF-8', '-cp', `${classes};${snake}`,
            'com.uniyaml.lsp.LspMain', '--root', work], { stdio: ['pipe', 'pipe', 'pipe'] });

        const result = { diagnostics: [], completion: null, hover: null };
        let buffer = Buffer.alloc(0);
        const pending = new Map();
        let nextId = 10;

        const send = (message) => {
            const body = Buffer.from(JSON.stringify({ jsonrpc: '2.0', ...message }), 'utf8');
            server.stdin.write(`Content-Length: ${body.length}\r\n\r\n`);
            server.stdin.write(body);
        };

        server.stdout.on('data', (chunk) => {
            buffer = Buffer.concat([buffer, chunk]);
            while (true) {
                const headerEnd = buffer.indexOf('\r\n\r\n');
                if (headerEnd < 0) {
                    return;
                }
                const match = /Content-Length:\s*(\d+)/i.exec(buffer.slice(0, headerEnd).toString('utf8'));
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

                if (message.method === 'textDocument/publishDiagnostics'
                        && message.params.uri === uri) {
                    result.diagnostics = message.params.diagnostics || [];
                }
                if (message.id !== undefined && pending.has(message.id)) {
                    pending.get(message.id)(message.result);
                    pending.delete(message.id);
                }
            }
        });
        server.stderr.on('data', () => {});

        const request = (method, params) => new Promise((done, fail) => {
            const id = nextId++;
            const timer = setTimeout(() => fail(new Error('timeout: ' + method)), 8000);
            pending.set(id, (value) => {
                clearTimeout(timer);
                done(value);
            });
            send({ id, method, params });
        });

        (async () => {
            try {
                send({ id: 1, method: 'initialize', params: {} });
                send({ method: 'textDocument/didOpen', params: { textDocument: { uri, languageId: 'yaml', version: 1, text: doc } } });
                await new Promise((r) => setTimeout(r, 400));

                // 指令补全：顶层（两个环境都该有）
                result.directive = await request('textDocument/completion',
                    { textDocument: { uri }, position: { line: 0, character: 0 } });

                // 物品 id 补全：`item: ` 值为空（需要 registry + names）
                result.completion = await request('textDocument/completion', {
                    textDocument: { uri },
                    position: { line: 10, character: 12 }
                });

                // 悬停：配方类型（builtin 与 modded 各一次）
                result.hoverType = await request('textDocument/hover',
                    { textDocument: { uri }, position: { line: 2, character: 12 } });
                result.hoverModded = await request('textDocument/hover',
                    { textDocument: { uri }, position: { line: 2, character: 12 } });

                send({ id: 2, method: 'shutdown' });
                send({ method: 'exit' });
                setTimeout(() => {
                    server.kill();
                    resolve(result);
                }, 200);
            } catch (error) {
                server.kill();
                reject(error);
            }
        })();
    });
}

function labelCount(value) {
    if (Array.isArray(value)) {
        return value.length;
    }
    return value && Array.isArray(value.items) ? value.items.length : 0;
}

(async () => {
    const modes = ['cold', 'scan', 'warm'];
    const results = {};
    for (const mode of modes) {
        results[mode] = await session(prepare(mode));
    }

    const codes = (set) => [...new Set(set.diagnostics.map(d => d.code))].join(', ') || '（无）';
    const has = (set, code) => set.diagnostics.some(d => d.code === code);
    const pad = (text) => text.padEnd(12);
    console.log('\n=== 冷启动 / 零启动扫描 / 完整快照（同一份脚本）===');
    console.log(pad('') + modes.map(pad).join(''));
    console.log(pad('诊断码') + modes.map(m => pad(codes(results[m]))).join(''));
    console.log(pad('指令补全') + modes.map(m => pad(labelCount(results[m].directive) + ' 项')).join(''));
    console.log(pad('物品补全') + modes.map(m => pad(labelCount(results[m].completion) + ' 项')).join(''));
    console.log(pad('类型悬停') + modes.map(m => pad(results[m].hoverType ? '有' : '无')).join(''));
    for (const code of ['UY020', 'UY038', 'UY040', 'UY042']) {
        console.log(pad(code) + modes.map(m => pad(has(results[m], code) ? '有' : '无')).join(''));
    }
    console.log('');
})();
