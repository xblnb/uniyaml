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

// Fail with the reason instead of a bare "timeout" when the server classes were never built.
if (!fs.existsSync(classes) || !fs.existsSync(snake)) {
    console.error('probe: missing ' + (!fs.existsSync(classes) ? classes : snake)
        + '; run tools\\lsp-build.ps1 and tools\\lint.ps1 once');
    process.exit(1);
}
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
    '      - give: {item: minecraft:}',                              // 13 (item slot inside flow map)
    'on:',                                                             // 14
    '  - event: player.',                                              // 15 事件值 → 事件名
    '    do:',                                                         // 16
    '      - giv',                                                     // 17 动作名
    '      - give:',                                                   // 18
    '          item: minecraft:',                                      // 19 动作字段值 → 物品
    'tags:',                                                           // 20
    '  item:',                                                         // 21 标签种类
    '    c:ingots:',                                                   // 22 已有标签 id
    '      add:',                                                      // 23 add / replace
    '        - minecraft:',                                            // 24 成员值
    'loot:',                                                           // 25
    '  minecraft:blocks/iron_ore:',                                    // 26
    '    d',                                                           // 27 条目字段
    '    drops:',                                                      // 28
    '      - item: minecraft:',                                        // 29 掉落物品
    '        count: 3',                                                // 30 掉落字段
    'recipes_patch:',                                                  // 31
    '  - match: {type: create:crushing}',                              // 32
    '    replace_input:',                                              // 33
    '      - from: minecraft:iron_ore',                                // 34
    '        to: minecraft:copper_ore',                                // 35
    'items:',                                                          // 36
    '  uniyaml:probe_item:',                                           // 37
    '    rarity: rar',                                                 // 38 枚举值
    '    tool: pic',                                                   // 39 枚举值
    'blocks:',                                                         // 40
    '  uniyaml:probe_block:',                                          // 41
    '    sound: sto',                                                  // 42 枚举值
    '    block_type: sla',                                             // 43 枚举值
    'blocks:',                                                         // 44
    '  uniyaml:probe_block2:',                                         // 45
    '    lig',                                                         // 46 方块字段
    'items:',                                                          // 47
    '  uniyaml:probe_item2:',                                          // 48
    '    dur',                                                         // 49 物品字段
    'advancement:',                                                    // 50
    '  uniyaml:probe_adv:',                                            // 51
    '    fra',                                                         // 52 进度字段
    '    frame: goa',                                                  // 53 边框枚举
    'worldgen:',                                                       // 54
    '  uniyaml:probe_ore:',                                            // 55
    '    ore:',                                                        // 56
    '      blo',                                                       // 57 矿石字段
    '      block: minecraft:sto',                                      // 58 方块值
    'assert:',                                                         // 59
    '  - no_recipe_outputs: [minecraft:sto]',                          // 60 断言参数
    'generate:',                                                       // 61
    '  - for_each: {items: [minecraft:iron_ingot]}',                   // 62
    '    as: R',                                                       // 63
    '    reci',                                                        // 64 载荷指令
    'on:',                                                             // 65
    '  - event: player.logged_in',                                     // 66
    '    when:',                                                       // 67
    '      - player.hea',                                              // 68 表达式属性
    'recipe_remove:',                                                  // 69
    '  - typ',                                                         // 70 筛选器字段
    'topology:',                                                       // 71
    '  dis',                                                           // 72 拓扑字段
    'worldgen:',                                                       // 73
    '  uniyaml:probe_ore2:',                                           // 74
    '    ore:',                                                        // 75
    '      block: tie',                                                // 76 拼音
    '      block: 铁',                                                  // 77 中文名
    ''
].join('\n');
fs.writeFileSync(file, doc, 'utf8');
// 有零启动扫描的快照就带上，否则物品补全必然是 0 项（看不到候选集是否"对"）
const scan = path.join(root, 'x-lint', 'scan-out');
if (!fs.existsSync(scan)) {
    console.log('LSP-CONTEXT: SKIPPED (no x-lint/scan-out snapshot; run the zero-startup scan locally)');
    process.exit(0);
}
if (fs.existsSync(scan)) {
    for (const name of ['registry.json', 'names.en_us.json', 'names.zh_cn.json']) {
        if (fs.existsSync(path.join(scan, name))) {
            fs.copyFileSync(path.join(scan, name), path.join(work, 'config', 'uniyaml', name));
        }
    }
}
const uri = 'file:///' + file.replace(/\\/g, '/');

const lang = process.env.UNIYAML_LSP_LANG || '';
const localeArgs = lang
    ? ['-Duniyaml.lsp.lang=' + lang,
       '-Duniyaml.lsp.names=' + (lang === 'en' ? 'en_us' : 'zh_cn')]
    : [];
const server = spawn(java, ['-Dfile.encoding=UTF-8', ...localeArgs, '-cp', `${classes};${snake}`,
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
        ['flow 映射里的物品槽（give: {item: ）', 13, 29],
        ['on: 的事件值（event: player.）', 15, 18],
        ['on: 的动作名（- giv）', 17, 11],
        ['on: 动作字段值（give.item）', 19, 24],
        ['tags: 的种类（item:）', 21, 7],
        ['tags: 的标签 id（c:ingots:）', 22, 13],
        ['tags: 的编辑键（add:）', 23, 10],
        ['tags: 的成员值（- minecraft:）', 24, 20],
        ['loot: 的条目字段（d）', 27, 6],
        ['loot: 的掉落物品（item: minecraft:）', 29, 24],
        ['loot: 的掉落字段（count:）', 30, 15],
        ['recipes_patch: 的类型匹配（type: create:）', 32, 25],
        ['recipes_patch: 的替换项（from:）', 34, 31],
        ['recipes_patch: 的替换项（to:）', 35, 29],
        ['items: 的枚举值（rarity: rar）', 38, 17],
        ['items: 的枚举值（tool: pic）', 39, 15],
        ['blocks: 的枚举值（sound: sto）', 42, 17],
        ['blocks: 的枚举值（block_type: sla）', 43, 23],
        ['blocks: 的字段（lig）', 46, 7],
        ['items: 的字段（dur）', 49, 7],
        ['advancement: 的字段（fra）', 52, 8],
        ['advancement: 的边框枚举（frame: goa）', 53, 16],
        ['worldgen: 的矿石字段（blo）', 57, 10],
        ['worldgen: 的方块值（block: minecraft:sto）', 58, 30],
        ['assert: 的参数（no_recipe_outputs: [minecraft:sto]）', 60, 40],
        ['generate: 的载荷指令（reci）', 64, 8],
        ['when: 的表达式属性（player.hea）', 68, 19],
        ['recipe_remove: 的筛选字段（typ）', 70, 7],
        ['topology: 的字段（dis）', 72, 6],
        ['block 槽的拼音搜索（tie）', 76, 19],
        ['block 槽的中文搜索（铁）', 77, 17],
    ];
    let failures = 0;
    const check = (ok, name, detail) => {
        console.log(`  [${ok ? 'OK' : 'FAIL'}]   ${name}${ok ? '' : '  <- ' + detail}`);
        if (!ok) failures++;
    };

    // 英文环境：detail 应该是英文（跟游戏语言一致，不中英混排）
    if (lang === 'en') {
        const result = await request('textDocument/completion', {
            textDocument: { uri }, position: { line: 30, character: 15 }
        });
        const items = Array.isArray(result) ? result : (result && result.items) || [];
        const detail = String((items.find((i) => i.label === 'item') || {}).detail || '');
        check(detail === 'Item id', '英文环境下掉落字段 detail 是英文', detail);

        const hover = await request('textDocument/hover', {
            textDocument: { uri }, position: { line: 8, character: 24 }
        });
        const hoverRaw = JSON.stringify(hover || '');
        check(hover !== null && !/[\u4e00-\u9fff]/.test(hoverRaw),
            '英文环境下 type hover 无中文', hoverRaw.slice(0, 100));
    }

    for (const [name, line, character] of probes) {
        const result = await request('textDocument/completion', {
            textDocument: { uri }, position: { line, character }
        });
        const list = labels(result);
        console.log(`\n[${name}] 共 ${list.length} 项，前 8 个：`);
        console.log('  ' + (list.slice(0, 8).join(' | ') || '（无）'));
        if (lang === 'en') {
            // 物品/方块的 detail 是显示名（数据，可能没有英文名），不当作界面文案审计
            const visible = list.filter((label) => !String(label).includes(':')).map((label, index) => {
                const item = (Array.isArray(result) ? result : (result && result.items) || [])[index] || {};
                return String(label) + ' ' + String(item.detail || '');
            });
            check(visible.every((text) => !/[\u4e00-\u9fff]/.test(text)),
                '补全 label/detail 无中文', visible.filter((t) => /[\u4e00-\u9fff]/.test(t)).slice(0, 3).join(' | '));
        }
        if (name.startsWith('loot JSON')) {
            check(!list.some((l) => String(l).startsWith('minecraft:crafting_')),
                '战利品 JSON 的 type 不再给配方类型', list.slice(0, 3).join(','));
        } else if (name.startsWith('配方体')) {
            check(list.includes('ingredients'), '配方体内部给字段', list.join(','));
        } else if (name.startsWith('flow')) {
            check(list.length > 0, 'flow 映射里的物品槽有候选', '0 项');
            check(list.every((l) => String(l).includes(':')), '候选都是 namespace:id', list.slice(0, 3).join(','));
        } else if (name.startsWith('on: 的事件值')) {
            check(list.some((l) => String(l).startsWith('player.')), '事件值给事件名', list.join(','));
        } else if (name.startsWith('on: 的动作名')) {
            check(list.includes('give'), '动作名给动作 id', list.join(','));
        } else if (name.startsWith('on: 动作字段值')) {
            check(list.some((l) => String(l).startsWith('minecraft:')), '动作字段值给物品', list.slice(0, 3).join(','));
        } else if (name.startsWith('tags: 的种类')) {
            check(list.includes('block:'), '标签种类含 block', list.join(','));
            check(list.includes('item:'), '标签种类含 item', list.join(','));
        } else if (name.startsWith('tags: 的标签 id')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')), '标签 id 候选都是 namespace:path', list.slice(0, 3).join(','));
        } else if (name.startsWith('tags: 的编辑键')) {
            check(list.includes('add') && list.includes('replace'), '编辑键 add/replace', list.join(','));
        } else if (name.startsWith('tags: 的成员值')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')), '成员值给物品 id', list.slice(0, 3).join(','));
        } else if (name.startsWith('loot: 的条目字段')) {
            check(list.includes('drops'), '条目字段含 drops', list.join(','));
        } else if (name.startsWith('loot: 的掉落物品')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')), '掉落物品是 namespace:id', list.slice(0, 3).join(','));
        } else if (name.startsWith('loot: 的掉落字段')) {
            check(list.includes('chance') && list.includes('silk_touch_only'), '掉落字段含 chance/silk_touch_only', list.join(','));
        } else if (name.startsWith('recipes_patch: 的类型匹配')) {
            check(list.includes('create:crushing') || list.includes('minecraft:crafting_shaped'), '补丁的 type 给配方类型', list.slice(0, 3).join(','));
        } else if (name.startsWith('recipes_patch: 的替换项')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')), '替换项是 namespace:id', list.slice(0, 3).join(','));
        } else if (name.startsWith('items: 的枚举值（rarity')) {
            check(list.includes('rare'), 'rarity 枚举含 rare', list.join(','));
        } else if (name.startsWith('items: 的枚举值（tool')) {
            check(list.includes('pickaxe'), 'tool 枚举含 pickaxe', list.join(','));
        } else if (name.startsWith('blocks: 的枚举值（sound')) {
            check(list.includes('stone'), 'sound 枚举含 stone', list.join(','));
        } else if (name.startsWith('blocks: 的枚举值（block_type')) {
            check(list.includes('slab'), 'block_type 枚举含 slab', list.join(','));
        } else if (name.startsWith('blocks: 的字段')) {
            check(list.includes('light'), '方块字段含 light', list.join(','));
        } else if (name.startsWith('items: 的字段')) {
            check(list.includes('durability'), '物品字段含 durability', list.join(','));
        } else if (name.startsWith('advancement: 的字段')) {
            check(list.includes('frame'), '进度字段含 frame', list.join(','));
        } else if (name.startsWith('advancement: 的边框枚举')) {
            check(list.includes('goal'), '边框枚举含 goal', list.join(','));
        } else if (name.startsWith('worldgen: 的矿石字段')) {
            check(list.includes('block'), '矿石字段含 block', list.join(','));
        } else if (name.startsWith('worldgen: 的方块值')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')), '矿石方块值是 namespace:id', list.slice(0, 3).join(','));
        } else if (name.startsWith('assert: 的参数')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')), '断言参数是 namespace:id', list.slice(0, 3).join(','));
        } else if (name.startsWith('generate: 的载荷指令')) {
            check(list.some((l) => String(l).startsWith('recipes')), '载荷指令含 recipes', list.slice(0, 5).join(','));
        } else if (name.startsWith('when: 的表达式属性')) {
            check(list.includes('health'), 'when 里给当前事件的属性', list.join(','));
        } else if (name.startsWith('recipe_remove: 的筛选字段')) {
            check(list.includes('type'), '筛选字段含 type', list.join(','));
        } else if (name.startsWith('topology: 的字段')) {
            check(list.includes('disabled'), '拓扑字段含 disabled', list.join(','));
        } else if (name.startsWith('block 槽的拼音搜索')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')),
                '拼音 tie 命中铁类方块', list.slice(0, 3).join(','));
        } else if (name.startsWith('block 槽的中文搜索')) {
            check(list.length > 0 && list.every((l) => String(l).includes(':')),
                '中文 铁 命中方块', list.slice(0, 3).join(','));
        }
    }
    send({ id: 99, method: 'shutdown' });
    send({ method: 'exit' });
    console.log(failures === 0 ? '\nLSP-CONTEXT: OK' : `\nLSP-CONTEXT: FAILED (${failures})`);
    setTimeout(() => { server.kill(); process.exit(failures === 0 ? 0 : 1); }, 200);
})().catch((e) => { console.error('probe failed:', e.message); server.kill(); process.exit(1); });
