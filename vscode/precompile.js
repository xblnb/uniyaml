// Editor-side precompile: launch a headless game JVM from the player's own
// instance, stream its log, and turn the mod's report into editor diagnostics.
//
// Pure Node except for the small vscode surface passed in by extension.js.
const fs = require('fs');
const os = require('os');
const path = require('path');
const cp = require('child_process');

const PROFILE_DIR = /^(neoforge|forge)/i;

function findProfile(instanceDir) {
    const versions = path.join(instanceDir, 'versions');
    let names;
    try {
        names = fs.readdirSync(versions, { withFileTypes: true })
            .filter((entry) => entry.isDirectory() && PROFILE_DIR.test(entry.name))
            .map((entry) => entry.name)
            .sort()
            .reverse();
    } catch {
        return null;
    }
    for (const name of names) {
        const dir = path.join(versions, name);
        try {
            const json = fs.readdirSync(dir).find((file) => file.endsWith('.json'));
            if (json) {
                return { id: name, file: path.join(dir, json) };
            }
        } catch {
            // unreadable version dir: try the next one
        }
    }
    return null;
}

/** Read JSON, tolerating a UTF-8 BOM written by some Windows tools. */
function readJson(file) {
    const text = fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, '');
    return JSON.parse(text);
}
function classpath(profile, instanceDir) {
    const libraries = path.join(instanceDir, 'libraries');
    const separator = path.delimiter;
    const jars = [];
    for (const library of profile.libraries || []) {
        let artifact = library.downloads && library.downloads.artifact
            ? library.downloads.artifact.path
            : null;
        if (!artifact && library.name) {
            const parts = String(library.name).split(':');
            if (parts.length >= 3) {
                artifact = `${parts[0].replace(/\./g, '/')}/${parts[1]}/${parts[2]}/`
                    + `${parts[1]}-${parts[2]}.jar`;
            }
        }
        if (!artifact) {
            continue;
        }
        const full = path.join(libraries, artifact);
        if (fs.existsSync(full)) {
            jars.push(full);
        }
    }
    return { jars, text: jars.join(separator), separator };
}

function expand(value, ctx) {
    return String(value)
        .replace(/\$\{classpath_separator\}/g, ctx.separator)
        .replace(/\$\{library_directory\}/g, ctx.libraryDir)
        .replace(/\$\{version_name\}/g, ctx.versionName)
        .replace(/\$\{game_directory\}/g, ctx.gameDir)
        .replace(/\$\{assets_root\}/g, path.join(ctx.gameDir, 'assets'))
        .replace(/\$\{assets_index_name\}/g, ctx.assetsIndex);
}

/** Build the @argfile lines for a headless precompile run. */
function buildArgs(options) {
    const instanceDir = options.instanceDir;
    const data = readJson(options.profile.file);
    const ctx = {
        separator: path.delimiter,
        libraryDir: path.join(instanceDir, 'libraries'),
        versionName: data.id || options.profile.id,
        gameDir: instanceDir,
        assetsIndex: (data.assetIndex && data.assetIndex.id) || ''
    };
    const cpInfo = classpath(data, instanceDir);
    const worldDir = path.join(instanceDir, '.uniyaml-precompile');
    const lines = ['-cp', cpInfo.text];
    for (const arg of (data.arguments && data.arguments.jvm) || []) {
        const value = expand(arg, ctx);
        if (!value.includes('${')) {
            lines.push(value);
        }
    }
    if (options.heapMb) {
        lines.push('-Xmx' + options.heapMb + 'm');
    }
    lines.push('-Xms512m', '-XX:+UseSerialGC', '-XX:TieredStopAtLevel=1',
        '-XX:+ExitOnOutOfMemoryError',
        '-Dfml.queryResult=confirm', '-Duniyaml.precompile=true');

    const game = [];
    let target = false;
    for (const arg of (data.arguments && data.arguments.game) || []) {
        const value = expand(arg, ctx);
        if (value.includes('${')) {
            continue;
        }
        if (value === '--launchTarget') {
            target = true;
        }
        if (value === 'forgeclient') {
            game.push('forgeserver');
            continue;
        }
        game.push(value);
    }
    if (!target) {
        game.push('--launchTarget', 'forgeserver');
    }
    game.push('--nogui', '--gameDir', instanceDir, '--universe', worldDir,
        '--world', 'precompile');
    lines.push(data.mainClass, ...game);
    return { lines, worldDir, argfile: path.join(worldDir, 'precompile.args') };
}

/** Turn the mod's last-run report into plain diagnostic records. */
function reportDiagnostics(instanceDir) {
    const file = path.join(instanceDir, 'config', 'uniyaml', 'last-run.json');
    if (!fs.existsSync(file)) {
        return { ok: false, problems: [], reportFile: file };
    }
    let report;
    try {
        report = JSON.parse(fs.readFileSync(file, 'utf8'));
    } catch {
        return { ok: false, problems: [], reportFile: file };
    }
    const problems = (report.entries || [])
        .filter((entry) => entry.file)
        .map((entry) => ({
            file: entry.file,
            line: Math.max(1, entry.line || 1),
            message: entry.message
                ? entry.kind + ' `' + entry.id + '`: ' + entry.message
                : entry.kind + ' `' + entry.id + '` was not loaded by the game'
        }));
    return { ok: report.ok === true, problems, reportFile: file };
}

/**
 * Build the command handler and its VS Code resources.
 * deps: { vscode, javaLocator, config, resolveRoot, activeDocumentPath, tr }
 */
function createRunner(deps) {
    const { vscode, javaLocator, config, resolveRoot, activeDocumentPath, tr } = deps;
    let output = null;
    let diagnostics = null;

    function ensureResources() {
        if (!output) {
            output = vscode.window.createOutputChannel(tr('UniYAML 预编译', 'UniYAML Precompile'));
        }
        if (!diagnostics) {
            diagnostics = vscode.languages.createDiagnosticCollection('uniyaml-precompile');
        }
    }

    async function run() {
        ensureResources();
        const root = resolveRoot(activeDocumentPath());
        if (!root || !fs.existsSync(path.join(root, 'versions'))) {
            vscode.window.showWarningMessage(tr(
                'UniYAML: 请把 VS Code 打开在实例目录（含 versions/ 与 mods/）再预编译',
                'UniYAML: open the instance directory (with versions/ and mods/) before precompiling'));
            return;
        }
        const profile = findProfile(root);
        if (!profile) {
            vscode.window.showWarningMessage(tr(
                'UniYAML: 这个实例里没有 NeoForge/Forge 版本配置，请先安装加载器',
                'UniYAML: no NeoForge/Forge profile in this instance; install the loader first'));
            return;
        }
        const javaInfo = javaLocator.resolveJava(config().get('javaPath'));
        if (!javaInfo) {
            vscode.window.showWarningMessage(tr(
                'UniYAML: 找不到 Java。安装 JDK 21，或在设置里指定 uniyaml.javaPath',
                'UniYAML: Java not found. Install JDK 21 or set uniyaml.javaPath'));
            return;
        }
        const heapMb = Math.min(8192, Math.max(2048,
            Math.floor(os.totalmem() / 1024 / 1024 / 3)));
        const built = buildArgs({ instanceDir: root, profile, heapMb });
        fs.mkdirSync(built.worldDir, { recursive: true });
        fs.writeFileSync(path.join(built.worldDir, 'server.properties'),
            'level-type=minecraft\\:flat\n'
            + 'generate-structures=false\nonline-mode=false\n'
            + 'sync-chunk-writes=false\nmax-tick-time=-1\n');
        const eula = path.join(root, 'eula.txt');
        const createdEula = !fs.existsSync(eula);
        if (createdEula) {
            fs.writeFileSync(eula, 'eula=true\n');
        }
        fs.writeFileSync(built.argfile, built.lines.join('\n') + '\n');

        output.clear();
        output.show(true);
        output.appendLine('[precompile] java    ' + javaInfo.path);
        output.appendLine('[precompile] profile ' + profile.file);
        output.appendLine('[precompile] heap    ' + heapMb + ' MB');

        const child = cp.spawn(javaInfo.path, ['@' + built.argfile],
            { cwd: built.worldDir, stdio: ['ignore', 'pipe', 'pipe'] });
        child.stdout.on('data', (data) => output.append(data.toString()));
        child.stderr.on('data', (data) => output.append(data.toString()));

        const code = await vscode.window.withProgress({
            location: vscode.ProgressLocation.Notification,
            title: tr('UniYAML: 预编译（无窗口，日志在输出面板）',
                'UniYAML: precompiling (headless, see Output)'),
            cancellable: true
        }, (progress, token) => new Promise((resolve) => {
            token.onCancellationRequested(() => child.kill());
            progress.report({ message: tr('加载游戏与数据包…', 'loading the game and the datapack…') });
            child.on('exit', (exitCode) => resolve(exitCode === null ? 1 : exitCode));
        }));

        try {
            fs.rmSync(built.worldDir, { recursive: true, force: true });
            if (createdEula) {
                fs.rmSync(eula, { force: true });
            }
        } catch {
            // cleanup is best effort
        }

        const result = reportDiagnostics(root);
        diagnostics.clear();
        const byFile = new Map();
        for (const problem of result.problems) {
            const list = byFile.get(problem.file) || [];
            list.push(problem);
            byFile.set(problem.file, list);
        }
        for (const [file, problems] of byFile) {
            diagnostics.set(vscode.Uri.file(file), problems.map((problem) => {
                const range = new vscode.Range(problem.line - 1, 0, problem.line - 1, 400);
                const diagnostic = new vscode.Diagnostic(range, problem.message,
                    vscode.DiagnosticSeverity.Error);
                diagnostic.source = 'uniyaml-precompile';
                return diagnostic;
            }));
        }

        const count = result.problems.length;
        if (code === 0 && count === 0) {
            vscode.window.showInformationMessage(tr(
                'UniYAML: 预编译通过，游戏接受了全部内容',
                'UniYAML: precompile passed, the game accepted all content'));
            return;
        }
        const label = tr('查看问题', 'Show Problems');
        const template = tr('UniYAML: 预编译失败，游戏侧问题 {n} 条（退出码 {c}）',
            'UniYAML: precompile failed with {n} game-side problem(s) (exit {c})');
        const message = template.replace('{n}', count).replace('{c}', code);
        const picked = await vscode.window.showWarningMessage(message, label);
        if (picked === label) {
            vscode.commands.executeCommand('workbench.actions.view.problems');
        }
    }

    function dispose() {
        if (output) {
            output.dispose();
            output = null;
        }
        if (diagnostics) {
            diagnostics.dispose();
            diagnostics = null;
        }
    }

    return { run, dispose };
}

module.exports = {
    findProfile, classpath, buildArgs, reportDiagnostics, createRunner
};
