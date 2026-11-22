// Check relative links between the Markdown files we ship (docs/ + README).
// External links and pure anchors are skipped.
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const files = [];
for (const dir of ['docs']) {
    const full = path.join(root, dir);
    if (fs.existsSync(full)) {
        for (const name of fs.readdirSync(full)) {
            if (name.endsWith('.md')) {
                files.push(path.join(full, name));
            }
        }
    }
}
for (const name of ['README.md', 'README.zh-CN.md', 'THIRD_PARTY_NOTICES.md']) {
    const full = path.join(root, name);
    if (fs.existsSync(full)) {
        files.push(full);
    }
}

const bad = [];
let checked = 0;
for (const file of files) {
    const text = fs.readFileSync(file, 'utf8');
    const re = /\]\(([^)\s]+)\)/g;
    let match;
    while ((match = re.exec(text)) !== null) {
        const target = match[1];
        if (/^(https?:|mailto:|#)/.test(target)) {
            continue;
        }
        const clean = target.split('#')[0];
        if (!clean) {
            continue;
        }
        checked++;
        const resolved = path.resolve(path.dirname(file), clean);
        if (!fs.existsSync(resolved)) {
            const line = text.slice(0, match.index).split('\n').length;
            bad.push(`${path.relative(root, file)}:${line} -> ${target}`);
        }
    }
}

if (bad.length) {
    console.log('DOCS-LINKS: FAILED');
    for (const item of bad) {
        console.log('  ' + item);
    }
    process.exit(1);
}
console.log(`DOCS-LINKS: OK (${checked} relative links in ${files.length} files)`);
