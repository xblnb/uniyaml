// English-mode audit for UniYAML's user-facing text.
//   node tools/i18n-audit.js
// Gate (must be 0):
//   * lint output over examples/community/runs scripts in English mode;
//   * JSON Schema output (--schema) in English mode;
//   * CJK string literals in vscode/extension.js that are not tr('zh', 'en') pairs.
// Informational: Java literals that are neither bilingual pairs nor Diagnostic
// arguments (helper-built text; translated at Diagnostic/render time).
const { execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const javaHome = process.env.JAVA_HOME || '';
const javaExe = javaHome ? path.join(javaHome, 'bin', 'java.exe') : 'java';
const cp = path.join(root, 'x-lint', 'classes') + ';' + path.join(root, '.tools', 'snakeyaml-2.2.jar');
const CJK = /[\u4e00-\u9fff]/;

function runLint(args) {
    try {
        return execFileSync(javaExe, ['-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
            '-Duniyaml.lang=en', '-cp', cp, 'com.uniyaml.cli.LintMain', ...args],
            { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
    } catch (error) {
        return String(error.stdout || '') + String(error.stderr || '');
    }
}

function auditLint() {
    const targets = [
        path.join(root, 'examples', 'scripts'),
        path.join(root, 'examples', 'community-modpack', 'scripts'),
        path.join(root, 'runs', 'server', 'config', 'uniyaml', 'scripts')
    ].filter((dir) => fs.existsSync(dir));
    const ui = runLint(targets).split('\n')
        .filter((line) => line.trim().length > 0)
        .filter((line) => !/^\s*\d+ \| /.test(line));
    return { lines: ui.length, bad: ui.filter((line) => CJK.test(line)) };
}

function auditSchema() {
    return runLint(['--schema']).split('\n')
        .filter((line) => line.trim().length > 0 && CJK.test(line));
}

function auditContracts() {
    const contracts = path.join(root, 'runs', 'server', 'config', 'uniyaml', 'contracts');
    if (!fs.existsSync(contracts)) {
        return [];
    }
    return runLint(['--contracts-report']).split('\n')
        .filter((line) => line.trim().length > 0 && CJK.test(line));
}
function auditExtension() {
    // Every JS file in vscode/ may contain user-visible text; each literal must be a tr() pair.
    const bad = [];
    const files = fs.readdirSync(path.join(root, 'vscode')).filter((name) => name.endsWith('.js'));
    for (const name of files) {
        const file = path.join(root, 'vscode', name);
        const content = fs.readFileSync(file, 'utf8');
        const re = /'([^'\n]*[\u4e00-\u9fff][^'\n]*)'/g;
        let match;
        while ((match = re.exec(content)) !== null) {
            const before = content.slice(Math.max(0, match.index - 40), match.index);
            if (!/tr\(\s*$/.test(before)) {
                const line = content.slice(0, match.index).split('\n').length;
                bad.push(name + ':' + line + ': ' + match[0].slice(0, 80));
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
                if (/Diagnostic\.(error|warning|info)\(|withHint\(|fields\.(fail|warn|enumValue)\(|duplicate\(/.test(recent)) {
                    continue;
                }
                const re = /"([^"\n]*[\u4e00-\u9fff][^"\n]*)"/g;
                let match;
                while ((match = re.exec(line)) !== null) {
                    const before = line.slice(0, match.index);
                    const after = line.slice(match.index + match[0].length);
                    // 双语对：{"中文", "English"} 或 Docs.fmt("中文", ...) / L10n.tr("中文", ...)
                    const paired = /(Docs\.fmt|L10n\.tr|LspText\.detail|Docs\.tr|DocsMsg\.msg)\(\s*$/.test(before)
                        || /^\s*,\s*"/.test(after);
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
const schemaBad = auditSchema();
const contractsBad = auditContracts();
const ext = auditExtension();
const javaBad = auditJava();

console.log(`lint UI lines: ${lint.lines}, with CJK: ${lint.bad.length}`);
for (const line of lint.bad.slice(0, 5)) {
    console.log('  ' + line.trim().slice(0, 100));
}
console.log(`JSON Schema (--schema) CJK lines: ${schemaBad.length}`);
for (const line of schemaBad.slice(0, 5)) {
    console.log('  ' + line.trim().slice(0, 100));
}
console.log(`extension CJK outside tr(): ${ext.length}`);
for (const line of ext.slice(0, 5)) {
    console.log('  ' + line);
}
console.log(`java CJK backlog (helper-built, translated later): ${javaBad.length}`);
for (const line of javaBad.slice(0, 15)) {
    console.log('  ' + line);
}
const failed = lint.bad.length + schemaBad.length + contractsBad.length + ext.length > 0;
console.log(failed ? 'I18N-AUDIT: FAILED' : 'I18N-AUDIT: OK');
console.log('scope: user-facing runtime surfaces (diagnostics, CLI results, JSON Schema, contracts ' +
    'report, extension, LSP). The *-check self-test harness in LintMain stays Chinese ' +
    '(developer regression output).');
process.exit(failed ? 1 : 0);
