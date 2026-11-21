// Probe how completion behaves in three different YAML contexts.
// Prints the first few labels per position so we can see whether the
// candidate set matches the enclosing structure.
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const classes = path.join(root, 'x-lint', 'lsp-classes');
const snake = path.join(root, '.tools', 'snakeyaml-2.2.jar');
const java = path.join(process.env.JAVA_HOME || '', 'bin', process.platform === 'win32' ? 'java.exe' : 'java');

const work = path.join(root, 'x-lint', 'probe-completion');
const file = path.join(work, 'config', 'uniyaml', 'scripts', 'p.yaml');
fs.rmSync(work, { recursive: true, force: true });
fs.mkdirSync(path.dirname(file), { recursive: true });

const doc = [
    'datapack:',                                                       // 0
    '  data/mymod/loot_table/chest:',                                  // 1
    '    pools:',                                                      // 2
    '      - rolls: 1',                                                // 3
    '        entries:',                                                // 4
    '          - type: minecraft:',                                     // 5  (value slot in loot JSON)
    'recipes:',                                                        // 6
    '  uniyaml:a:',                                                    // 7
    '    type: minecraft:crafting_shapeless',                          // 8
    '    ',                                                            // 9  (body, empty prefix: should be fields)
    'on:',                                                             // 10
    '  - event: player.logged_in',                                     // 11
    '    do:',                                                         // 12
    '      - give: {item: ',                                           // 13 (item slot inside flow map)
    ''
].join('\n');
fs.writeFileSync(file, doc, 'utf8');
const uri = 'file:///' + file.replace(/\\/g, '/');

const server = spawn(java, ['-Dfile.encoding=UTF-8', '-cp', `${classes};${snake}`,
    'com.uniyaml.lsp.LspMain', '--root', work], { stdio: ['pipe', 'pipe', 'pipe'] });

let buffer = Buffer.alloc(0);
const pending = new Map();
let nextId = 1;
const send = (m) => {
    const b = Buffer.from(JSON.stringify({ jsonrpc: '2.0', ...m }), 'utf8');
    server.stdin.write(`Content-Length: ${b.length}\r\n\r\n`);
    server.stdin.write(b);
};
server.stdout.on('data', (chunk) => {
    buffer = Buffer.concat([buffer, chunk]);
    for (;;) {
        const h = buffer.indexOf('\r\n\r\n');
        if (h < 0) return;
        const m = /Content-Length:\s*(\d+)/i.exec(buffer.slice(0, h).toString());
        if (!m) { buffer = buffer.slice(h + 4); continue; }
        const n = Number(m[1]); const s = h + 4;
        if (buffer.length < s + n) return;
        const msg = JSON.parse(buffer.slice(s, s + n).toString());
        buffer = buffer.slice(s + n);
        if (msg.id !== undefined && pending.has(msg.id)) { pending.get(msg.id)(msg.result); pending.delete(msg.id); }
    }
});
server.stderr.on('data', () => {});

const request = (method, params) => new Promise((done, fail) => {
    const id = nextId++;
    const timer = setTimeout(() => fail(new Error('timeout ' + method)), 8000);
    pending.set(id, (v) => { clearTimeout(timer); done(v); });
    send({ id, method, params });
});

const labels = (result) => {
    const items = Array.isArray(result) ? result : (result && result.items) || [];
    return items.map((i) => i.label).filter(Boolean);
};

(async () => {
    send({ id: 0, method: 'initialize', params: {} });
    send({ method: 'textDocument/didOpen', params: { textDocument: { uri, languageId: 'yaml', version: 1, text: doc } } });
    await new Promise((r) => setTimeout(r, 400));

    const probes = [
        ['loot JSON 的值槽（第 6 行 type: minecraft:）', 5, 33],
        ['配方体内部空行（第 10 行缩进 4）', 9, 4],
        ['flow 映射里的物品槽（give: {item: ）', 13, 27],
    ];
    for (const [name, line, character] of probes) {
        const result = await request('textDocument/completion', {
            textDocument: { uri }, position: { line, character }
        });
        const list = labels(result);
        console.log(`\n[${name}] 共 ${list.length} 项，前 8 个：`);
        console.log('  ' + (list.slice(0, 8).join(' | ') || '（无）'));
    }
    send({ id: 99, method: 'shutdown' });
    send({ method: 'exit' });
    setTimeout(() => { server.kill(); process.exit(0); }, 200);
})().catch((e) => { console.error('probe failed:', e.message); server.kill(); process.exit(1); });
