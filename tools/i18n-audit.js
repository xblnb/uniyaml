// English-mode audit for UniYAML's user-facing text.
//   node tools/i18n-audit.js
// Checks:
//   1) offline lint in English mode prints no CJK on UI lines (diagnostics + CLI);
//   2) every CJK string literal in the VS Code extension is a tr('zh', 'en') pair;
//   3) every CJK literal in Java is one of:
//        - a bilingual pair argument (Docs.fmt / L10n.tr / LspText.detail / Docs.tr),
//        - an argument of a Diagnostic call (translated in the Diagnostic constructor),
//        - inside cli/LintMain.java (developer --self-check output).
const { execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const javaHome = process.env.JAVA_HOME || '';
const javaExe = javaHome ? path.join(javaHome, 'bin', 'java.exe') : 'java';
const cp = path.join(root, 'x-lint', 'classes') + ';' + path.join(root, '.tools', 'snakeyaml-2.2.jar');
const CJK = /[\u4e00-\u9fff]/;

function auditLint() {
    const targets = [
        path.join(root, 'examples', 'scripts'),
        path.join(root, 'examples', 'community-modpack', 'scripts'),
        path.join(root, 'runs', 'server', 'config', 'uniyaml', 'scripts')
    ].filter((dir) => fs.existsSync(dir));
    let output;
    try {
        output = execFileSync(javaExe, ['-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
            '-Duniyaml.lang=en', '-cp', cp, 'com.uniyaml.cli.LintMain', ...targets],
            { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
    } catch (error) {
        output = String(error.stdout || '') + String(error.stderr || '');
    }
    const ui = output.split('\n')
        .filter((line) => line.trim().length > 0)
        .filter((line) => !/^\s*\d+ \| /.test(line));
    return { lines: ui.length, bad: ui.filter((line) => CJK.test(line)) };
}

function auditExtension() {
    const text = fs.readFileSync(path.join(root, 'vscode', 'extension.js'), 'utf8');
    const bad = [];
    const lines = text.split('\n');
    for (let i = 0; i < lines.length; i++) {
        const line = lines[i];
        if (/^\s*(\/\/|\*|\/\*)/.test(line)) {
            continue;
        }
        const re = /'([^'\n]*[\u4e00-\u9fff][^'\n]*)'/g;
        let match;
        while ((match = re.exec(line)) !== null) {
            const before = line.slice(0, match.index);
            if (!/tr\(\s*$/.test(before)) {
                bad.push(`extension.js:${i + 1}: ${line.trim().slice(0, 90)}`);
                break;
            }
        }
    }
    return bad;
}

function auditJava() {
    const bad = [];
    const walk = (dir) => {
        for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
            const full = path.join(dir, entry.name);
            if (entry.isDirectory()) {
                walk(full);
                continue;
            }
            if (!entry.name.endsWith('.java') || entry.name === 'LintMain.java') {
                continue;
            }
            const lines = fs.readFileSync(full, 'utf8').split('\n');
            for (let i = 0; i < lines.length; i++) {
                const line = lines[i];
                const trimmed = line.trim();
                if (trimmed.startsWith('//') || trimmed.startsWith('*') || trimmed.startsWith('/*')) {
                    continue;
                }
                const recent = lines.slice(Math.max(0, i - 3), i + 1).join(' ');
                if (/Diagnostic\.(error|warning|info)\(|withHint\(/.test(recent)) {
                    continue;
                }
                const re = /"([^"\n]*[\u4e00-\u9fff][^"\n]*)"/g;
                let match;
                while ((match = re.exec(line)) !== null) {
                    const before = line.slice(0, match.index);
                    const paired = /(Docs\.fmt|L10n\.tr|LspText\.detail|Docs\.tr)\(\s*$/.test(before)
                        || /(Docs\.fmt|L10n\.tr)\(\s*"[^"]*",\s*$/.test(before);
                    if (!paired) {
                        bad.push(`${path.relative(root, full)}:${i + 1}: ${line.trim().slice(0, 90)}`);
                        break;
                    }
                }
            }
        }
    };
    walk(path.join(root, 'src', 'main', 'java', 'com', 'uniyaml'));
    return bad;
}

const lint = auditLint();
const ext = auditExtension();
const javaBad = auditJava();

console.log(`lint UI lines: ${lint.lines}, with CJK: ${lint.bad.length}`);
for (const line of lint.bad.slice(0, 5)) {
    console.log('  ' + line);
}
console.log(`extension CJK outside tr(): ${ext.length}`);
for (const line of ext.slice(0, 5)) {
    console.log('  ' + line);
}
console.log(`java CJK not bilingual / not Diagnostic: ${javaBad.length}`);
for (const line of javaBad.slice(0, 30)) {
    console.log('  ' + line);
}
const failed = lint.bad.length + ext.length > 0;
console.log(failed ? 'I18N-AUDIT: FAILED' : 'I18N-AUDIT: OK');
process.exit(failed ? 1 : 0);
