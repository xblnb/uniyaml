// UniYAML VS Code extension: no dependencies, plain JSON-RPC to the Java language server.
const vscode = require('vscode');
const cp = require('child_process');
const fs = require('fs');
const path = require('path');
const discover = require('./discover');
const javaLocator = require('./java');
const precompileSupport = require('./precompile');

function log(...args) {
    const line = args.map((value) => String(value)).join(' ');
    try {
        console.log('[uniyaml]', ...args);
        if (output) {
            output.appendLine(line);
        }
    } catch (error) {
        // Logging failures are non-fatal.
    }
}

let server = null;
let restartAttempts = 0;
let extensionContext = null;
let diagnostics = null;
let output = null;
let statusItem = null;
let buffer = Buffer.alloc(0);
let nextId = 1;
const pending = new Map();

function config() {
    return vscode.workspace.getConfiguration('uniyaml');
}

// Interface language for the extension's own messages; mirrors the LSP choice
// (game language > settings > VS Code display language).
let interfaceLang = /^zh/i.test(String(vscode.env.language || '')) ? 'zh' : 'en';

function setInterfaceLang(lang) {
    interfaceLang = String(lang || '').toLowerCase().startsWith('zh') ? 'zh' : 'en';
}

function tr(zh, en) {
    return interfaceLang === 'zh' ? zh : en;
}
function workspaceRoot() {
    const folder = vscode.workspace.workspaceFolders && vscode.workspace.workspaceFolders[0];
    return folder ? folder.uri.fsPath : '';
}

/** Settings may use ${workspaceFolder} so no machine-specific absolute path is committed. */
function resolveSetting(value) {
    if (!value) {
        return value;
    }
    return String(value).replace(/\$\{workspaceFolder\}/g, workspaceRoot())
        .split(path.delimiter)
        .join(path.delimiter);
}

function send(message) {
    if (!server) {
        return;
    }
    const body = Buffer.from(JSON.stringify(message), 'utf8');
    server.stdin.write(`Content-Length: ${body.length}\r\n\r\n`);
    server.stdin.write(body);
}

function request(method, params) {
    return new Promise((resolve) => {
        if (!server) {
            resolve(null);
            return;
        }
        const id = nextId++;
        // Do not spin the completion box forever when the server hangs or exits.
        const timer = setTimeout(() => {
            pending.delete(id);
            resolve(null);
        }, 5000);
        pending.set(id, (value) => {
            clearTimeout(timer);
            resolve(value);
        });
        send({ jsonrpc: '2.0', id, method, params });
    });
}

const inlineIconTypes = new Map();
const inlineIconTimers = new Map();
const savedTexts = new Map();

function clearInlineIcons(editor) {
    if (!editor) {
        return;
    }
    for (const type of inlineIconTypes.values()) {
        editor.setDecorations(type, []);
    }
}

async function refreshInlineIcons(editor) {
    if (!editor || !isUniYamlDocument(editor.document)
            || config().get('inlineItemIcons') === false || !server) {
        clearInlineIcons(editor);
        return;
    }
    const result = await request('uniyaml/itemIcons', {
        textDocument: { uri: documentId(editor.document) }
    });
    if (!Array.isArray(result)) {
        clearInlineIcons(editor);
        return;
    }
    const groups = new Map();
    for (const item of result) {
        if (!item || !item.icon || !item.range) {
            continue;
        }
        if (!groups.has(item.icon)) {
            groups.set(item.icon, []);
        }
        groups.get(item.icon).push(new vscode.Range(
            item.range.start.line, item.range.start.character,
            item.range.end.line, item.range.end.character));
    }
    for (const [icon, ranges] of groups) {
        if (!inlineIconTypes.has(icon)) {
            inlineIconTypes.set(icon, vscode.window.createTextEditorDecorationType({
                before: {
                    contentIconPath: vscode.Uri.parse(icon),
                    width: '16px',
                    height: '16px',
                    margin: '0 4px 0 0'
                }
            }));
        }
        editor.setDecorations(inlineIconTypes.get(icon), ranges);
    }
    for (const [icon, type] of inlineIconTypes) {
        if (!groups.has(icon)) {
            editor.setDecorations(type, []);
        }
    }
}

function scheduleInlineIcons(editor) {
    if (!editor) {
        return;
    }
    const key = editor.document.uri.toString();
    clearTimeout(inlineIconTimers.get(key));
    inlineIconTimers.set(key, setTimeout(() => refreshInlineIcons(editor), 300));
}
function activeDocumentPath() {
    return (vscode.window.activeTextEditor && vscode.window.activeTextEditor.document.fileName) || '';
}

/**
 * Language server classpath: explicit setting > serverJar > auto-detected in mods/.
 * The last one is the zero-config path for players: the mod jar embeds SnakeYAML and the LSP.
 */
function resolveServerClasspath(documentPath) {
    const explicit = resolveSetting(config().get('lspClasspath'));
    if (explicit) {
        return explicit;
    }
    const jar = resolveSetting(config().get('serverJar'));
    if (jar) {
        return jar;
    }
    return discover.findServerJar({
        workspaceFolder: workspaceRoot(),
        documentPath: documentPath || activeDocumentPath()
    });
}

/** Project root: explicit setting > inferred <instance> from the file path > workspace folder. */
/**
 * Interface language for the LSP: explicit setting > game language (options.txt)
 * > which names snapshot exists > VS Code display language. The item display
 * names use the same language, otherwise you get English UI with Chinese names.
 */
function detectLocale(root) {
    const setting = String(config().get('locale') || 'auto').toLowerCase();
    if (setting.startsWith('zh')) {
        return { lang: 'zh', names: 'zh_cn' };
    }
    if (setting.startsWith('en')) {
        return { lang: 'en', names: 'en_us' };
    }
    if (root) {
        try {
            const options = fs.readFileSync(path.join(root, 'options.txt'), 'utf8');
            const match = /^lang:(\S+)/m.exec(options);
            if (match) {
                const code = match[1].replace('-', '_').toLowerCase();
                return { lang: code.startsWith('zh') ? 'zh' : 'en', names: code };
            }
        } catch (ignored) {
            // no options.txt (server-style instance), fall through
        }
        try {
            const dir = path.join(root, 'config', 'uniyaml');
            const hasZh = fs.existsSync(path.join(dir, 'names.zh_cn.json'));
            const hasEn = fs.existsSync(path.join(dir, 'names.en_us.json'));
            if (hasZh && !hasEn) {
                return { lang: 'zh', names: 'zh_cn' };
            }
            if (hasEn && !hasZh) {
                return { lang: 'en', names: 'en_us' };
            }
        } catch (ignored) {
            // ignore
        }
    }
    const chinese = /^zh/i.test(String(vscode.env.language || ''));
    return chinese ? { lang: 'zh', names: 'zh_cn' } : { lang: 'en', names: 'en_us' };
}
function resolveRoot(documentPath) {
    const explicit = resolveSetting(config().get('root'));
    if (explicit) {
        return explicit;
    }
    return discover.instanceRootFrom(documentPath || activeDocumentPath()) || workspaceRoot();
}

function promptForJar() {
    vscode.window.showWarningMessage(
        tr('UniYAML: 没找到 uniyaml-*.jar。把扩展设置里的 serverJar 指向 mods 里的 uniyaml jar 即可。', 'UniYAML: no uniyaml-*.jar found. Point the serverJar setting at the mod jar in mods/.'),
        tr('选择 jar 文件', 'Select the jar')
    ).then(async (choice) => {
        if (choice !== tr('选择 jar 文件', 'Select the jar')) {
            return;
        }
        const picked = await vscode.window.showOpenDialog({
            canSelectMany: false,
            filters: { Jar: ['jar'] }
        });
        if (picked && picked[0]) {
            await config().update('serverJar', picked[0].fsPath, vscode.ConfigurationTarget.Global);
        }
    });
}

async function promptForJava() {
    const picked = await vscode.window.showOpenDialog({
        canSelectFiles: true,
        canSelectFolders: false,
        canSelectMany: false,
        title: tr('选择 java.exe（JDK 21）', 'Select java.exe (JDK 21)'),
        filters: process.platform === 'win32' ? { 'Java': ['exe'] } : undefined
    });
    if (!picked || picked.length === 0) {
        return;
    }
    const chosen = picked[0].fsPath;
    await config().update('javaPath', chosen, vscode.ConfigurationTarget.Global);
    log(tr('已选择 Java：', 'Java selected: ') + chosen);
    restartServer();
}

function restartServer() {
    if (server) {
        server.kill();
        server = null;
    }
    if (extensionContext) {
        start(extensionContext, vscode.window.activeTextEditor
            ? vscode.window.activeTextEditor.document : undefined);
    }
}

function start(context, document) {
    if (server) {
        return;
    }
    const documentPath = document ? document.fileName : activeDocumentPath();
    const classpath = resolveServerClasspath(documentPath);
    if (!classpath) {
        promptForJar();
        return;
    }
    const javaInfo = javaLocator.resolveJava(config().get('javaPath'));
    if (!javaInfo) {
        log(tr('未找到 Java：设置 uniyaml.javaPath，或安装 JDK 21', 'Java not found: set uniyaml.javaPath or install JDK 21'));
        promptForJava();
        return;
    }
    const java = javaInfo.path;
    log(tr('使用 Java（', 'Using Java (') + javaInfo.source + '）：' + java);
    const root = resolveRoot(documentPath);
    const locale = detectLocale(root);
    setInterfaceLang(locale.lang);
    const args = ['-Dfile.encoding=UTF-8',
        '-Duniyaml.lsp.lang=' + locale.lang,
        '-Duniyaml.lsp.names=' + locale.names,
        '-cp', classpath, 'com.uniyaml.lsp.LspMain'];
    if (root) {
        args.push('--root', root);
    }
    const recipes = resolveSetting(config().get('recipesPath'));
    if (recipes) {
        args.push('--recipes', recipes);
    }
    const contracts = resolveSetting(config().get('contractsPath'));
    if (contracts) {
        args.push('--contracts', contracts);
    }

    server = cp.spawn(java, args, { stdio: ['pipe', 'pipe', 'pipe'] });
    log('LSP spawn pid=' + server.pid);
    server.on('error', (error) => {
        server = null;
        const hint = error.code === 'ENOENT'
            ? tr('找不到 Java。安装 JDK 21，或在设置里指定 uniyaml.javaPath', 'Java not found. Install JDK 21 or set uniyaml.javaPath.')
            : error.message;
        vscode.window.showErrorMessage(tr('UniYAML: 无法启动 Java 语言服务器', 'UniYAML: failed to start the Java language server') + ` (${java}): ${hint}`);
        if (error.code === 'ENOENT') {
            promptForJava();
        }
    });
    server.stderr.on('data', (chunk) => log('[lsp stderr] ' + chunk.toString()));
    server.stdout.on('data', (chunk) => onData(chunk));
    server.on('exit', (code) => {
        log('LSP exit code=' + code);
        server = null;
        if (code !== 0 && restartAttempts < 3 && extensionContext) {
            restartAttempts++;
            log('LSP restart attempt ' + restartAttempts);
            setTimeout(() => {
                if (!server && extensionContext) {
                    start(extensionContext, vscode.window.activeTextEditor
                        ? vscode.window.activeTextEditor.document : undefined);
                }
            }, 1500);
        }
    });

    send({ jsonrpc: '2.0', id: nextId++, method: 'initialize', params: { capabilities: {} } });
    send({ jsonrpc: '2.0', method: 'initialized', params: {} });
    context.subscriptions.push({ dispose: () => { if (server) { server.kill(); } } });
}

function onData(chunk) {
    buffer = Buffer.concat([buffer, chunk]);
    while (true) {
        const headerEnd = buffer.indexOf('\r\n\r\n');
        if (headerEnd < 0) {
            return;
        }
        const header = buffer.slice(0, headerEnd).toString('ascii');
        const match = /Content-Length:\s*(\d+)/i.exec(header);
        if (!match) {
            buffer = buffer.slice(headerEnd + 4);
            continue;
        }
        const length = parseInt(match[1], 10);
        const start = headerEnd + 4;
        if (buffer.length < start + length) {
            return;
        }
        const body = buffer.slice(start, start + length).toString('utf8');
        buffer = buffer.slice(start + length);
        try {
            handle(JSON.parse(body));
        } catch (error) {
            console.error(tr('[uniyaml] 解析消息失败', '[uniyaml] failed to parse a message'), error);
        }
    }
}

function handle(message) {
    if (message.method === 'textDocument/publishDiagnostics') {
        applyDiagnostics(message.params);
        return;
    }
    if (message.id !== undefined && pending.has(message.id)) {
        const resolve = pending.get(message.id);
        pending.delete(message.id);
        resolve(message.result);
    }
}

function applyDiagnostics(params) {
    if (config().get('diagnostics') === false) {
        diagnostics.clear();
        return;
    }
    const uri = vscode.Uri.parse(params.uri);
    const showHints = config().get('recipeHints') !== false;
    const items = (params.diagnostics || []).filter((item) => showHints || item.code !== 'UY200').map((item) => {
        const diagnostic = new vscode.Diagnostic(toRange(item.range), item.message,
            item.severity === 1 ? vscode.DiagnosticSeverity.Error
                : item.severity === 2 ? vscode.DiagnosticSeverity.Warning
                    : item.severity === 3 ? vscode.DiagnosticSeverity.Information
                        : vscode.DiagnosticSeverity.Hint);
        diagnostic.code = item.code;
        diagnostic.source = 'uniyaml';
        return diagnostic;
    });
    diagnostics.set(uri, items);
}

function toRange(range) {
    return new vscode.Range(range.start.line, range.start.character, range.end.line, range.end.character);
}

function toLspRange(range) {
    return {
        start: { line: range.start.line, character: range.start.character },
        end: { line: range.end.line, character: range.end.character }
    };
}


function completionKind(kind) {
    switch (kind) {
        case 9: return vscode.CompletionItemKind.Module;
        case 12: return vscode.CompletionItemKind.Value;
        case 13: return vscode.CompletionItemKind.Enum;
        case 14: return vscode.CompletionItemKind.Keyword;
        case 15: return vscode.CompletionItemKind.Snippet;
        default: return vscode.CompletionItemKind.Text;
    }
}

const semanticLegend = new vscode.SemanticTokensLegend(
    ['namespace', 'property', 'number', 'keyword'], []);
const semanticProvider = {
    async provideDocumentSemanticTokens(document) {
        if (!server || !isUniYamlDocument(document)) {
            return new vscode.SemanticTokens(new Uint32Array(0));
        }
        const result = await request('textDocument/semanticTokens/full', {
            textDocument: { uri: documentId(document) }
        });
        const data = result && Array.isArray(result.data) ? result.data : [];
        return new vscode.SemanticTokens(new Uint32Array(data));
    },
    async provideDocumentRangeSemanticTokens(document, range) {
        if (!server || !isUniYamlDocument(document)) {
            return new vscode.SemanticTokens(new Uint32Array(0));
        }
        const result = await request('textDocument/semanticTokens/range', {
            textDocument: { uri: documentId(document) },
            range: toLspRange(range)
        });
        const data = result && Array.isArray(result.data) ? result.data : [];
        return new vscode.SemanticTokens(new Uint32Array(data));
    }
};

function trustedMarkdown(value) {
    const markdown = new vscode.MarkdownString(String(value));
    markdown.isTrusted = { enabledCommands: ['uniyaml.showRecipeJson', 'uniyaml.replaceWithExample'] };
    return markdown;
}

function toCompletionItem(item) {
    const completion = new vscode.CompletionItem(String(item.label || ''), completionKind(item.kind));
    if (item.detail) {
        completion.detail = String(item.detail);
    }
    if (item.documentation) {
        const value = typeof item.documentation === 'string'
            ? item.documentation
            : (item.documentation.value || '');
        if (value) {
            completion.documentation = trustedMarkdown(value);
        }
    }
    if (item.insertText) {
        completion.insertText = item.insertTextFormat === 2
            ? new vscode.SnippetString(String(item.insertText))
            : String(item.insertText);
    }
    if (item.filterText) {
        completion.filterText = String(item.filterText);
    }
    if (item.sortText) {
        completion.sortText = String(item.sortText);
    }
    return completion;
}

/** Replace range: eat the id/tag/word backwards from the cursor, including `#`. */
function tokenRange(document, position) {
    const line = document.lineAt(position.line).text;
    let start = position.character;
    while (start > 0 && /[A-Za-z0-9_:#./\-]|[\u4e00-\u9fff]/.test(line.charAt(start - 1))) {
        start--;
    }
    return new vscode.Range(position.line, start, position.line, position.character);
}

const completionProvider = {
    async provideCompletionItems(document, position) {
        if (!server) {
            log('completion skipped: server not running');
            return new vscode.CompletionList([], false);
        }
        // Manual triggers (Ctrl+Space) may arrive before didOpen.
        openDocument(document);
        if (!isUniYamlDocument(document)) {
            log('completion skipped: not UniYAML ' + document.fileName);
            return new vscode.CompletionList([], false);
        }
        const result = await request('textDocument/completion', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character }
        });
        if (!result) {
            log('completion timeout/empty at ' + position.line + ':' + position.character);
        }
        // The LSP may return CompletionItem[] or CompletionList {items, isIncomplete}.
        const rawItems = Array.isArray(result)
            ? result
            : (result && Array.isArray(result.items) ? result.items : []);
        const replaceLineFlags = rawItems.map((item) => !!(item && item.yamlReplaceLine));
        const items = rawItems.map(toCompletionItem);
        log('completion ' + position.line + ':' + position.character + ' items=' + items.length);
        if (statusItem) {
            statusItem.text = '$(symbol-method) UniYAML ' + items.length;
        }
        const range = tokenRange(document, position);
        const lineLength = document.lineAt(position.line).text.length;
        items.forEach((item, index) => {
            item.range = replaceLineFlags[index]
                ? new vscode.Range(position.line, 0, position.line, lineLength)
                : range;
        });
        // VS Code must be told the list is incomplete, otherwise it only filters the first
        // response locally and later keystrokes never ask the server again.
        const incomplete = result && typeof result.isIncomplete === 'boolean'
            ? result.isIncomplete
            : items.length > 0;
        return new vscode.CompletionList(items, incomplete);
    }
};
const hoverProvider = {
    async provideHover(document, position) {
        if (!server || !isUniYamlDocument(document)) {
            return null;
        }
        const result = await request('textDocument/hover', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character }
        });
        if (!result || !result.contents) {
            return null;
        }
        const contents = Array.isArray(result.contents) ? result.contents : [result.contents];
        const markdown = contents
            .map((entry) => (typeof entry === 'string' ? entry : (entry.value || '')))
            .filter(Boolean)
            .join('\n\n');
        if (!markdown) {
            return null;
        }
        const range = result.range ? toRange(result.range) : undefined;
        return new vscode.Hover(new vscode.MarkdownString(markdown), range);
    }
};

const definitionProvider = {
    async provideDefinition(document, position) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/definition', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character }
        });
        const locations = Array.isArray(result) ? result : (result ? [result] : []);
        return locations.map((location) => new vscode.Location(
            vscode.Uri.parse(location.uri), toRange(location.range)));
    }
};


function toDocumentSymbol(symbol) {
    const range = toRange(symbol.range);
    const selection = symbol.selectionRange ? toRange(symbol.selectionRange) : range;
    const result = new vscode.DocumentSymbol(symbol.name, '', symbol.kind || 19,
        range, selection);
    if (Array.isArray(symbol.children)) {
        result.children = symbol.children.map(toDocumentSymbol);
    }
    return result;
}

const documentSymbolProvider = {
    async provideDocumentSymbols(document) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        if (config().get('expandedOutline') !== false) {
            const expanded = await request('uniyaml/expandedSymbols', {
                textDocument: { uri: documentId(document) }
            });
            if (Array.isArray(expanded) && expanded.length
                    && expanded.every((item) => item && item.location)) {
                return expanded.map((item) => new vscode.SymbolInformation(
                    item.name, item.kind || 19, '',
                    new vscode.Location(vscode.Uri.parse(item.location.uri),
                        toRange(item.location.range))));
            }
        }
        const result = await request('textDocument/documentSymbol', {
            textDocument: { uri: documentId(document) }
        });
        return Array.isArray(result) ? result.map(toDocumentSymbol) : [];
    }
};

const foldingProvider = {
    async provideFoldingRanges(document) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/foldingRange', {
            textDocument: { uri: documentId(document) }
        });
        return (Array.isArray(result) ? result : []).map((range) =>
            new vscode.FoldingRange(range.startLine, range.endLine,
                range.kind === 'comment' ? vscode.FoldingRangeKind.Comment
                    : vscode.FoldingRangeKind.Region));
    }
};

const highlightProvider = {
    async provideDocumentHighlights(document, position) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/documentHighlight', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character }
        });
        return (Array.isArray(result) ? result : []).map((item) =>
            new vscode.DocumentHighlight(toRange(item.range), item.kind));
    }
};

const referenceProvider = {
    async provideReferences(document, position) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/references', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character },
            context: { includeDeclaration: true }
        });
        return (Array.isArray(result) ? result : []).map((item) =>
            new vscode.Location(vscode.Uri.parse(item.uri), toRange(item.range)));
    }
};

const renameProvider = {
    async prepareRename(document, position) {
        if (!server || !isUniYamlDocument(document)) {
            return null;
        }
        const result = await request('textDocument/prepareRename', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character }
        });
        if (!result) {
            return null;
        }
        return { range: toRange(result.range), placeholder: result.placeholder };
    },
    async provideRenameEdits(document, position, newName) {
        if (!server || !isUniYamlDocument(document)) {
            return null;
        }
        const result = await request('textDocument/rename', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character },
            newName
        });
        if (!result || !result.changes) {
            return null;
        }
        const edit = new vscode.WorkspaceEdit();
        for (const [uri, edits] of Object.entries(result.changes)) {
            for (const change of edits) {
                edit.replace(vscode.Uri.parse(uri), toRange(change.range), change.newText);
            }
        }
        return edit;
    }
};

const documentLinkProvider = {
    async provideDocumentLinks(document) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/documentLink', {
            textDocument: { uri: documentId(document) }
        });
        return (Array.isArray(result) ? result : [])
            .filter((item) => item && item.range && item.target)
            .map((item) => {
                const link = new vscode.DocumentLink(toRange(item.range),
                    vscode.Uri.parse(item.target));
                link.tooltip = item.tooltip;
                return link;
            });
    }
};

const inlayHintProvider = {
    async provideInlayHints(document) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/inlayHint', {
            textDocument: { uri: documentId(document) },
            range: {
                start: { line: 0, character: 0 },
                end: { line: document.lineCount, character: 0 }
            }
        });
        return (Array.isArray(result) ? result : []).map((hint) => {
            const inlay = new vscode.InlayHint(
                new vscode.Position(hint.position.line, hint.position.character),
                hint.label,
                hint.kind === 2 ? vscode.InlayHintKind.Parameter : vscode.InlayHintKind.Type);
            inlay.paddingLeft = hint.paddingLeft === true;
            return inlay;
        });
    }
};

const codeLensProvider = {
    async provideCodeLenses(document) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/codeLens', {
            textDocument: { uri: documentId(document) }
        });
        return (Array.isArray(result) ? result : []).map((lens) => {
            const command = lens.command || {};
            return new vscode.CodeLens(toRange(lens.range), {
                title: command.title || '',
                command: command.command || '',
                arguments: command.arguments || []
            });
        });
    }
};

function toSelectionRange(node) {
    return new vscode.SelectionRange(
        toRange(node.range),
        node.parent ? toSelectionRange(node.parent) : undefined);
}

const selectionRangeProvider = {
    async provideSelectionRanges(document, positions) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/selectionRange', {
            textDocument: { uri: documentId(document) },
            positions: positions.map((position) => ({
                line: position.line,
                character: position.character
            }))
        });
        return (Array.isArray(result) ? result : []).map(toSelectionRange);
    }
};

const formattingProvider = {
    async provideDocumentFormattingEdits(document) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/formatting', {
            textDocument: { uri: documentId(document) },
            options: { tabSize: 2, insertSpaces: true }
        });
        return (Array.isArray(result) ? result : []).map((edit) =>
            vscode.TextEdit.replace(toRange(edit.range), edit.newText));
    }
};

// "Format selection": the server still derives indent from the whole file, but only the
// selected lines are rewritten.
const rangeFormattingProvider = {
    async provideDocumentRangeFormattingEdits(document, range) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/rangeFormatting', {
            textDocument: { uri: documentId(document) },
            range: toLspRange(range),
            options: { tabSize: 2, insertSpaces: true }
        });
        return (Array.isArray(result) ? result : []).map((edit) =>
            vscode.TextEdit.replace(toRange(edit.range), edit.newText));
    }
};

// Auto-indent on Enter: one line, leading whitespace only.
const onTypeFormattingProvider = {
    async provideOnTypeFormattingEdits(document, position, ch) {
        if (!server || !isUniYamlDocument(document)) {
            return [];
        }
        const result = await request('textDocument/onTypeFormatting', {
            textDocument: { uri: documentId(document) },
            position: { line: position.line, character: position.character },
            ch: ch || '\n',
            options: { tabSize: 2, insertSpaces: true }
        });
        return (Array.isArray(result) ? result : []).map((edit) =>
            vscode.TextEdit.replace(toRange(edit.range), edit.newText));
    }
};

const workspaceSymbolProvider = {
    async provideWorkspaceSymbols(query) {
        if (!server) {
            return [];
        }
        const result = await request('workspace/symbol', { query: query || '' });
        return (Array.isArray(result) ? result : []).map((item) =>
            new vscode.SymbolInformation(item.name, item.kind || 19, '',
                new vscode.Location(vscode.Uri.parse(item.location.uri),
                    toRange(item.location.range))));
    }
};

function isUniYamlDocument(document) {
    const normalized = document.fileName.replace(/\\/g, '/').toLowerCase();
    if (!normalized.endsWith('.yaml') && !normalized.endsWith('.yml')
        && !normalized.endsWith('.uyaml')) {
        // registry.json / recipes.json also live under uniyaml/ but are not scripts.
        return false;
    }
    if (normalized.endsWith('.uyaml')) {
        return true;
    }
    if (normalized.includes('/uniyaml/')) {
        return true;
    }
    // Enable for files outside uniyaml/ whose content looks like a UniYAML script.
    try {
        if (document.getText().includes('recipes:')) {
            return true;
        }
    } catch (error) {
        // The document is not ready yet.
    }
    return config().get('allYaml') === true;
}

/** Auto-trigger completion on an indented empty line after Enter. */
function maybeAutoSuggest(event) {
    if (!isUniYamlDocument(event.document)) {
        return;
    }
    const change = event.contentChanges[0];
    if (!change || change.text.indexOf('\n') < 0) {
        return;
    }
    const nextLine = change.range.start.line + 1;
    if (nextLine >= event.document.lineCount) {
        return;
    }
    if (event.document.lineAt(nextLine).text.trim() !== '') {
        return;
    }
    log('auto suggest after newline at line ' + nextLine);
    setTimeout(() => {
        const editor = vscode.window.activeTextEditor;
        if (editor && editor.document === event.document) {
            vscode.commands.executeCommand('editor.action.triggerSuggest');
        }
    }, 40);
}

function documentId(document) {
    return document.uri.toString();
}

const openedUris = new Set();

function openDocument(document, force) {
    const uri = documentId(document);
    if (!force && openedUris.has(uri)) {
        return;
    }
    openedUris.add(uri);
    send({
        jsonrpc: '2.0',
        method: 'textDocument/didOpen',
        params: {
            textDocument: {
                uri: documentId(document),
                languageId: 'yaml',
                version: document.version,
                text: document.getText()
            }
        }
    });
}

/** Turn UY042/UY043 into a one-click "accept impact" quick fix. */
const codeActionProvider = {
    async provideCodeActions(document, range, context) {
        if (!server || !isUniYamlDocument(document) || !context.diagnostics.length) {
            return [];
        }
        const result = await request('textDocument/codeAction', {
            textDocument: { uri: documentId(document) },
            range: toLspRange(range),
            context: {
                diagnostics: context.diagnostics.map((diagnostic) => ({
                    code: diagnostic.code,
                    range: toLspRange(diagnostic.range),
                    message: diagnostic.message
                }))
            }
        });
        if (!Array.isArray(result)) {
            return [];
        }
        return result.map((action) => {
            const fix = new vscode.CodeAction(action.title, vscode.CodeActionKind.QuickFix);
            fix.edit = new vscode.WorkspaceEdit();
            const changes = (action.edit && action.edit.changes) || {};
            for (const target of Object.keys(changes)) {
                for (const edit of changes[target]) {
                    fix.edit.replace(vscode.Uri.parse(target), toRange(edit.range), edit.newText);
                }
            }
            if (action.command) {
                fix.command = {
                    title: action.command.title,
                    command: action.command.command,
                    arguments: action.command.arguments
                };
            }
            return fix;
        });
    }
};

function indentOfLine(text) {
    const match = text.match(/^\s*/);
    return match ? match[0].length : 0;
}

/** Whether the line is a direct child of `recipes:` (so results: is not a recipe id). */
function isDirectChildOfRecipes(lines, index) {
    const indent = indentOfLine(lines[index]);
    for (let i = index - 1; i >= 0; i--) {
        const raw = lines[i];
        if (!raw.trim() || raw.trim().startsWith('#')) {
            continue;
        }
        if (indentOfLine(raw) < indent) {
            return raw.trim() === 'recipes:';
        }
    }
    return false;
}

/** Open the example JSON in a virtual document (nothing written to disk). */
async function showRecipeJson(recipeId) {
    const result = await request('uniyaml/recipeJson', { id: recipeId });
    if (!result || !result.json) {
        vscode.window.showWarningMessage(tr('UniYAML: 没有找到示例 ', 'UniYAML: example not found for ') + recipeId);
        return;
    }
    let content = result.json;
    try {
        content = JSON.stringify(JSON.parse(content), null, 2);
    } catch (error) {
        // Keep the original text.
    }
    const document = await vscode.workspace.openTextDocument({ language: 'json', content });
    await vscode.window.showTextDocument(document, { preview: true });
}

/** Convert the example JSON to YAML, replacing the current recipe or inserting one. */
async function replaceWithExample(recipeId) {
    const editor = vscode.window.activeTextEditor;
    if (!editor) {
        return;
    }
    const template = await request('uniyaml/recipeTemplate', { id: recipeId });
    if (!template || !template.type || !Array.isArray(template.fields)) {
        vscode.window.showWarningMessage(tr('UniYAML: 无法解析示例 ', 'UniYAML: cannot parse example for ') + recipeId);
        return;
    }
    const document = editor.document;
    const lines = document.getText().split(/\r?\n/);
    const cursorLine = editor.selection.active.line;

    let recipeLine = -1;
    for (let i = Math.min(cursorLine, lines.length - 1); i >= 0; i--) {
        const raw = lines[i];
        if (!raw.trim() || raw.trim().startsWith('#')) {
            continue;
        }
        const trimmed = raw.trim();
        if (trimmed === 'recipes:') {
            break;
        }
        if (/^[^\s#].*:\s*$/.test(trimmed) && isDirectChildOfRecipes(lines, i)) {
            recipeLine = i;
            break;
        }
    }

    if (recipeLine >= 0) {
        const idIndent = indentOfLine(lines[recipeLine]);
        let end = recipeLine;
        for (let i = recipeLine + 1; i < lines.length; i++) {
            const raw = lines[i];
            if (!raw.trim() || raw.trim().startsWith('#')) {
                end = i;
                continue;
            }
            if (indentOfLine(raw) <= idIndent) {
                break;
            }
            end = i;
        }
        const key = lines[recipeLine].trim().replace(/:\s*$/, '');
        const block = [' '.repeat(idIndent) + key + ':',
            ' '.repeat(idIndent + 2) + 'type: ' + template.type];
        for (const line of template.fields) {
            block.push(' '.repeat(idIndent + 2) + line);
        }
        const range = new vscode.Range(recipeLine, 0, end, lines[end].length);
        const applied = await editor.edit(builder => builder.replace(range, block.join('\n')));
        if (!applied) {
            vscode.window.showWarningMessage(tr('UniYAML: 替换失败（文档只读？）', 'UniYAML: replace failed (is the document read-only?)'));
        }
        return;
    }

    const base = ' '.repeat(indentOfLine(lines[cursorLine] || ''));
    const block = ['recipes:', base + '  ' + recipeId + ':',
        base + '    type: ' + template.type];
    for (const line of template.fields) {
        block.push(base + '    ' + line);
    }
    await editor.edit(builder => builder.insert(editor.selection.active, block.join('\n')));
}

async function copyId(value) {
    await vscode.env.clipboard.writeText(String(value || ''));
    vscode.window.setStatusBarMessage(tr('UniYAML: 已复制 ', 'UniYAML: copied ') + value, 2000);
}

function readJsonFile(file) {
    try {
        return JSON.parse(fs.readFileSync(file, 'utf8'));
    } catch {
        return null;
    }
}

function loadDisplayNames(root) {
    const names = {};
    const dir = path.join(root, 'config', 'uniyaml');
    for (const locale of ['en_us', 'zh_cn']) {
        const parsed = readJsonFile(path.join(dir, `names.${locale}.json`));
        if (!parsed) {
            continue;
        }
        const values = parsed.names || parsed;
        for (const [id, name] of Object.entries(values)) {
            if (typeof name === 'string' && name && !name.startsWith('%')) {
                const clean = name.replace(/§./g, '').trim();
                if (clean) {
                    names[id] = clean;
                }
            }
        }
    }
    return names;
}

async function pickItem() {
    const root = workspaceRoot();
    if (!root) {
        vscode.window.showWarningMessage(tr('UniYAML: 请先打开包含 config/uniyaml 的实例目录', 'UniYAML: open an instance directory that contains config/uniyaml first'));
        return;
    }
    const registry = readJsonFile(path.join(root, 'config', 'uniyaml', 'registry.json'));
    if (!registry) {
        vscode.window.showWarningMessage(tr('UniYAML: 没有 registry.json，请先启动一次服务端', 'UniYAML: no registry.json; start the server once'));
        return;
    }
    const names = loadDisplayNames(root);
    const client = readJsonFile(path.join(root, 'config', 'uniyaml', 'client.json'));
    const textures = new Set(client && Array.isArray(client.textures) ? client.textures : []);
    const ids = [...new Set([...(registry.items || []), ...(registry.blocks || [])])];
    const items = ids.map((id) => {
        const colon = id.indexOf(':');
        const namespace = colon < 0 ? 'minecraft' : id.substring(0, colon);
        const resource = colon < 0 ? id : id.substring(colon + 1);
        let icon = null;
        for (const kind of ['item', 'block']) {
            const candidate = path.join(root, 'config', 'uniyaml', 'icons',
                namespace, kind, `${resource}.png`);
            if (textures.has(`${namespace}:${kind}/${resource}`)
                    && fs.existsSync(candidate)) {
                icon = candidate;
                break;
            }
        }
        return {
            label: names[id] || id,
            description: id,
            iconPath: icon ? vscode.Uri.file(icon) : undefined,
            id
        };
    });
    items.sort((a, b) => a.label.localeCompare(b.label));
    const picked = await vscode.window.showQuickPick(items, {
        placeHolder: tr('选择物品 / 方块（可输入中文名或 id）', 'Pick an item / block (search by name or id)'),
        matchOnDescription: true,
        ignoreFocusOut: true
    });
    if (!picked) {
        return;
    }
    const editor = vscode.window.activeTextEditor;
    if (!editor) {
        await vscode.env.clipboard.writeText(picked.id);
        vscode.window.setStatusBarMessage(tr('UniYAML: 已复制 ', 'UniYAML: copied ') + picked.id, 2000);
        return;
    }
    await editor.edit((edit) => edit.replace(editor.selection, picked.id));
    vscode.window.setStatusBarMessage(tr('UniYAML: 已插入 ', 'UniYAML: inserted ') + picked.id, 2000);
}

function htmlEscape(value) {
    return String(value == null ? '' : value)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

function safeEditHtml(impact) {
    const title = tr('安全修改', 'Safe edit');
    const action = tr('应用修改', 'Apply changes');
    const only = impact.lostSources || [];
    const extra = impact.gainedSources || [];
    const count = only.length;
    const summary = count
        ? tr('修改后，', 'After the change, ') + count + tr(' 个物品失去唯一配方来源。', ' item(s) lose their only recipe source.')
        : tr('当前修改没有让任何物品失去唯一配方来源。', 'No item loses its only recipe source.');
    const rows = only.map((row) => {
        const detail = tr('修改前：', 'Before:') + (row.before || []).join(', ');
        return '<div class="row"><span class="warn">!</span><code>'
            + htmlEscape(row.item) + '</code><span class="detail">'
            + htmlEscape(detail) + '</span></div>';
    }).join('');
    const extraRows = extra.map((row) => {
        const detail = tr('新增：', 'Added:') + (row.after || []).join(', ');
        return '<div class="row muted"><span class="ok">✓</span><code>'
            + htmlEscape(row.item) + '</code><span class="detail">'
            + htmlEscape(detail) + '</span></div>';
    }).join('');
    return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<style>
  :root { color-scheme: light dark; }
  html, body { height: 100%; }
  body { margin: 0; padding: 16px; font-family: var(--vscode-font-family); color: var(--vscode-foreground); background: var(--vscode-editor-background); box-sizing: border-box; overflow: auto; }
  .dialog { max-width: 760px; margin: 0 auto; border: 1px solid var(--vscode-widget-border); background: var(--vscode-editorWidget-background); box-shadow: 0 8px 24px rgba(0,0,0,.25); }
  .head { display: flex; align-items: center; gap: 10px; padding: 16px 20px; border-bottom: 1px solid var(--vscode-widget-border); }
  .head .icon { width: 22px; height: 22px; border-radius: 50%; background: var(--vscode-inputValidation-warningBorder); color: var(--vscode-editor-background); display: flex; align-items: center; justify-content: center; font-weight: 700; }
  h1 { font-size: 16px; margin: 0; font-weight: 600; margin-right: auto; }
  .head-actions { display: flex; gap: 6px; }
  .head-actions button { padding: 4px 10px; font-size: 12px; }
  .body { padding: 16px 20px; }
  .summary { font-weight: 600; margin: 0 0 12px; }
  .meta { color: var(--vscode-descriptionForeground); font-size: 12px; margin-bottom: 14px; }
  .section { margin: 12px 0; }
  .section h2 { font-size: 13px; margin: 0 0 6px; color: var(--vscode-descriptionForeground); font-weight: 600; }
  .row { display: flex; align-items: baseline; gap: 8px; padding: 5px 0; border-bottom: 1px solid var(--vscode-widget-border); }
  .row code { color: var(--vscode-textPreformat-foreground); }
  .row .detail { color: var(--vscode-descriptionForeground); font-size: 12px; }
  .warn { color: var(--vscode-editorWarning-foreground); font-weight: 700; }
  .ok { color: var(--vscode-testing-iconPassed, #3fb950); }
  .muted { opacity: .8; }
  .empty { color: var(--vscode-descriptionForeground); font-style: italic; }
  .note { margin-top: 16px; padding: 10px 12px; background: var(--vscode-textBlockQuote-background); border-left: 3px solid var(--vscode-textBlockQuote-border); color: var(--vscode-descriptionForeground); font-size: 12px; line-height: 1.5; overflow-wrap: anywhere; }
  .footer { position: fixed; left: 0; right: 0; bottom: 0; display: flex; justify-content: flex-end; gap: 8px; padding: 12px 20px; border-top: 1px solid var(--vscode-widget-border); background: var(--vscode-editorWidget-background); z-index: 10; }
  button { padding: 6px 14px; border: 1px solid var(--vscode-button-border, transparent); cursor: pointer; font-size: 13px; }
  button.primary { background: var(--vscode-button-background); color: var(--vscode-button-foreground); }
  button.secondary { background: var(--vscode-button-secondaryBackground); color: var(--vscode-button-secondaryForeground); }
  button:hover { filter: brightness(1.1); }
</style>
</head>
<body>
  <div class="dialog">
    <div class="head"><span class="icon">!</span><h1>${title}</h1><div class="head-actions"><button class="secondary" data-action="preview">${tr('查看差异', 'View diff')}</button><button class="secondary" data-action="cancel">${tr('取消', 'Cancel')}</button><button class="primary" data-action="apply">${action}</button></div></div>
    <div class="body">
      <p class="summary">${htmlEscape(summary)}</p>
      <div class="meta">tr('分析范围：', 'Scope: ')${htmlEscape(impact.analysisScope || tr('配方层', 'Recipe layer'))} · 基线配方 ${htmlEscape(impact.baselineRecipes || 0)} 条</div>
      <div class="section">
        <h2>失去唯一配方来源（${count}）</h2>
        ${rows || '<div class="empty">' + tr('无。', 'None.') + '</div>'}
      </div>
      <div class="section">
        <h2>新增来源（${extra.length}）</h2>
        ${extraRows || '<div class="empty">' + tr('无。', 'None.') + '</div>'}
      </div>
      <div class="note">仅分析配方层来源，不含战利品/交易/世界生成。</div>
    </div>
  </div>
  <script>
    const vscode = acquireVsCodeApi();
    document.querySelectorAll('button[data-action]').forEach((button) => {
      button.addEventListener('click', () => vscode.postMessage({ action: button.dataset.action }));
    });
  </script>
</body>
</html>`;
}

async function openTextDiff(oldText, newText, title) {
    const left = await vscode.workspace.openTextDocument({ language: 'yaml', content: oldText });
    const right = await vscode.workspace.openTextDocument({ language: 'yaml', content: newText });
    await vscode.commands.executeCommand('vscode.diff', left.uri, right.uri, title, { preview: true });
}

function showSafeEditPanel(impact, options) {
    const panel = vscode.window.createWebviewPanel('uniyaml.safeEdit',
        tr('安全修改', 'Safe edit'),
        vscode.ViewColumn.Active,
        { enableScripts: true, retainContextWhenHidden: true });
    panel.webview.html = safeEditHtml(impact);
    panel.webview.onDidReceiveMessage(async (message) => {
        if (!message || !message.action) {
            return;
        }
        if (message.action === 'cancel') {
            panel.dispose();
            return;
        }
        if (message.action === 'preview') {
            const document = options.document;
            const oldText = savedTexts.get(document.uri.toString()) || document.getText();
            await openTextDiff(oldText, document.getText(), tr('安全修改预览', 'Safe edit preview'));
            return;
        }
        if (message.action === 'apply') {
            await options.document.save();
            vscode.window.setStatusBarMessage(tr('UniYAML: 已应用修改', 'UniYAML: changes applied'), 3000);
            panel.dispose();
        }
    });
    panel.reveal(vscode.ViewColumn.Active);
}

async function safeModify() {
    const editor = vscode.window.activeTextEditor;
    if (!editor || !isUniYamlDocument(editor.document)) {
        vscode.window.showWarningMessage(tr('UniYAML: 请在 YAML 文件上执行安全修改', 'UniYAML: run safe edit on a YAML file'));
        return;
    }
    const key = editor.document.uri.toString();
    const original = savedTexts.get(key);
    if (!original) {
        vscode.window.showInformationMessage(tr('UniYAML: 还没有保存过这个文件，无法比较修改', 'UniYAML: this file has never been saved, cannot diff'));
        return;
    }
    if (original === editor.document.getText()) {
        vscode.window.showInformationMessage(tr('UniYAML: 当前文档没有未保存的修改', 'UniYAML: no unsaved changes in this document'));
        return;
    }
    const impact = await request('uniyaml/modifyImpact', {
        textDocument: { uri: documentId(editor.document) },
        originalText: original
    });
    if (!impact || impact.error) {
        vscode.window.showWarningMessage('UniYAML: '
            + ((impact && impact.error) || tr('修改影响分析失败', 'Impact analysis failed')));
        return;
    }
    showSafeEditPanel(impact, { document: editor.document });
}

async function createIncludeFile(documentUri, relativePath) {
    if (!documentUri || !relativePath) {
        return;
    }
    const source = await vscode.workspace.openTextDocument(vscode.Uri.parse(documentUri));
    const target = path.resolve(path.dirname(source.fileName), relativePath);
    const uri = vscode.Uri.file(target);
    try {
        await vscode.workspace.fs.stat(uri);
    } catch {
        await vscode.workspace.fs.writeFile(uri, Buffer.from('# created by UniYAML\n', 'utf8'));
    }
    const document = await vscode.workspace.openTextDocument(uri);
    await vscode.window.showTextDocument(document);
}

async function renameAt(documentUri, line, character) {
    const document = await vscode.workspace.openTextDocument(vscode.Uri.parse(documentUri));
    const editor = await vscode.window.showTextDocument(document);
    const position = new vscode.Position(line, character);
    editor.selection = new vscode.Selection(position, position);
    editor.revealRange(new vscode.Range(position, position));
    await vscode.commands.executeCommand('editor.action.rename');
}

function activate(context) {
    extensionContext = context;
    diagnostics = vscode.languages.createDiagnosticCollection('uniyaml');
    context.subscriptions.push(diagnostics);
    output = vscode.window.createOutputChannel('UniYAML');
    context.subscriptions.push(output);

    statusItem = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Right, 100);
    statusItem.text = '$(symbol-method) UniYAML';
    statusItem.command = 'uniyaml.triggerSuggest';
    statusItem.tooltip = tr('点击触发 UniYAML 补全（也可用 Ctrl+Alt+Space）', 'Trigger UniYAML completions (or Ctrl+Alt+Space)');
    statusItem.show();
    context.subscriptions.push(statusItem);
    context.subscriptions.push(vscode.commands.registerCommand('uniyaml.triggerSuggest',
        () => vscode.commands.executeCommand('editor.action.triggerSuggest')));
    context.subscriptions.push(
        vscode.commands.registerCommand('uniyaml.showRecipeJson', showRecipeJson),
        vscode.commands.registerCommand('uniyaml.replaceWithExample', replaceWithExample),
        vscode.commands.registerCommand('uniyaml.createIncludeFile', createIncludeFile),
        vscode.commands.registerCommand('uniyaml.renameAt', renameAt),
        vscode.commands.registerCommand('uniyaml.copyId', copyId),
        vscode.commands.registerCommand('uniyaml.safeModify', safeModify),
        vscode.commands.registerCommand('uniyaml.pickItem', pickItem));

    const precompileRunner = precompileSupport.createRunner({
        vscode, javaLocator, config, resolveRoot, activeDocumentPath, tr
    });
    context.subscriptions.push({ dispose: () => precompileRunner.dispose() });
    context.subscriptions.push(vscode.commands.registerCommand('uniyaml.precompile',
        () => precompileRunner.run()));

    // Start only when the workspace really has UniYAML files.
    const initial = vscode.workspace.textDocuments.find(isUniYamlDocument);
    log('activate; initial=' + (initial ? initial.fileName : 'none')
        + '; language=' + (initial ? initial.languageId : '-'));
    if (initial) {
        start(context, initial);
        openDocument(initial);
    }

    vscode.workspace.onDidChangeConfiguration((event) => {
        if (event.affectsConfiguration('uniyaml')) {
            if (server) {
                server.kill();
                server = null;
            }
            start(context);
        }
    }, null, context.subscriptions);

    const yamlSelector = [
        { language: 'yaml' },
        { pattern: '**/*.yaml' },
        { pattern: '**/*.yml' },
        { pattern: '**/*.uyaml' }
    ];
    context.subscriptions.push(
        vscode.languages.registerCodeActionsProvider(yamlSelector, codeActionProvider, {
            providedCodeActionKinds: [vscode.CodeActionKind.QuickFix]
        }),
        vscode.languages.registerCompletionItemProvider(yamlSelector, completionProvider,
            ' ', ':', '#', '$', '{', '/', '.'),
        vscode.languages.registerHoverProvider(yamlSelector, hoverProvider),
        vscode.languages.registerDefinitionProvider(yamlSelector, definitionProvider),
        vscode.languages.registerDocumentSymbolProvider(yamlSelector, documentSymbolProvider),
        vscode.languages.registerFoldingRangeProvider(yamlSelector, foldingProvider),
        vscode.languages.registerDocumentHighlightProvider(yamlSelector, highlightProvider),
        vscode.languages.registerReferenceProvider(yamlSelector, referenceProvider),
        vscode.languages.registerRenameProvider(yamlSelector, renameProvider),
        vscode.languages.registerDocumentLinkProvider(yamlSelector, documentLinkProvider),
        vscode.languages.registerWorkspaceSymbolProvider(workspaceSymbolProvider),
        vscode.languages.registerInlayHintsProvider(yamlSelector, inlayHintProvider),
        vscode.languages.registerDocumentFormattingEditProvider(yamlSelector, formattingProvider),
        vscode.languages.registerDocumentRangeFormattingEditProvider(yamlSelector,
            rangeFormattingProvider),
        vscode.languages.registerOnTypeFormattingEditProvider(yamlSelector,
            onTypeFormattingProvider, '\n'),
        vscode.languages.registerCodeLensProvider(yamlSelector, codeLensProvider),
        vscode.languages.registerSelectionRangeProvider(yamlSelector, selectionRangeProvider),
        vscode.languages.registerDocumentSemanticTokensProvider(yamlSelector,
            semanticProvider, semanticLegend)
    );
    // VS Code's willRename event carries only the old URIs, so the same server request is
    // sent right after a successful rename instead. Its edits only touch the include /
    // extends lines of other script files, never the renamed file itself.
    context.subscriptions.push(vscode.workspace.onDidRenameFiles(async (event) => {
        if (!server) {
            return;
        }
        const files = event.files
            .filter((file) => /\.(yaml|yml)$/i.test(file.newUri.fsPath))
            .map((file) => ({
                oldUri: file.oldUri.toString(),
                newUri: file.newUri.toString()
            }));
        if (files.length === 0) {
            return;
        }
        const result = await request('workspace/willRenameFiles', { files });
        if (!result || !result.changes || typeof result.changes !== 'object') {
            return;
        }
        const edit = new vscode.WorkspaceEdit();
        let changed = 0;
        for (const [uri, edits] of Object.entries(result.changes)) {
            const target = vscode.Uri.parse(uri);
            for (const item of Array.isArray(edits) ? edits : []) {
                edit.replace(target, toRange(item.range), item.newText);
                changed++;
            }
        }
        if (changed > 0 && await vscode.workspace.applyEdit(edit)) {
            log(`rename fix-up: updated ${changed} include reference(s)`);
        }
    }));
    log('providers registered');
    let healthFailures = 0;
    const healthTimer = setInterval(() => {
        if (server && server.exitCode === null && !server.killed) {
            healthFailures = 0;
            return;
        }
        if (server) {
            log('LSP health check: process dead');
            server = null;
        }
        if (healthFailures >= 5) {
            return;
        }
        healthFailures++;
        start(context, vscode.window.activeTextEditor
            ? vscode.window.activeTextEditor.document : undefined);
    }, 5000);
    context.subscriptions.push({ dispose: () => clearInterval(healthTimer) });

    async function pullDiagnostics(document) {
        if (config().get('diagnostics') === false || !server || !isUniYamlDocument(document)) {
            return;
        }
        try {
            const result = await request('textDocument/diagnostic', {
                textDocument: { uri: documentId(document) }
            });
            if (!result || result.kind !== 'full' || !Array.isArray(result.items)) {
                return;
            }
            const showHints = config().get('recipeHints') !== false;
            const items = result.items
                .filter((item) => showHints || item.code !== 'UY200')
                .map((item) => {
                const severity = item.severity === 1 ? vscode.DiagnosticSeverity.Error
                    : item.severity === 2 ? vscode.DiagnosticSeverity.Warning
                        : item.severity === 3 ? vscode.DiagnosticSeverity.Information
                            : vscode.DiagnosticSeverity.Hint;
                const diagnostic = new vscode.Diagnostic(
                    toRange(item.range), item.message || '', severity);
                diagnostic.code = item.code;
                diagnostic.source = item.source || 'uniyaml';
                return diagnostic;
            });
            diagnostics.set(vscode.Uri.parse(documentId(document)), items);
        } catch (error) {
            console.error('[uniyaml] pull diagnostics failed', error);
        }
    }

    const sync = (document) => {
        if (!server || !isUniYamlDocument(document)) {
            return;
        }
        send({
            jsonrpc: '2.0',
            method: 'textDocument/didChange',
            params: {
                textDocument: { uri: documentId(document) },
                contentChanges: [{ text: document.getText() }]
            }
        });
    };

    vscode.workspace.onDidOpenTextDocument((document) => {
        if (!isUniYamlDocument(document)) {
            return;
        }
        savedTexts.set(document.uri.toString(), document.getText());
        start(context, document);
        if (server) {
            openDocument(document);
        }
    }, null, context.subscriptions);

    vscode.workspace.onDidChangeTextDocument((event) => {
        sync(event.document);
        maybeAutoSuggest(event);
    }, null, context.subscriptions);
    vscode.workspace.onDidSaveTextDocument((document) => {
        savedTexts.set(document.uri.toString(), document.getText());
        sync(document);
        pullDiagnostics(document);
    }, null, context.subscriptions);
    vscode.workspace.onDidCloseTextDocument((document) => {
        savedTexts.delete(document.uri.toString());
        openedUris.delete(document.uri.toString());
    }, null, context.subscriptions);

    // /uniyaml probe all rewrites config/uniyaml/contracts/*.json on the server.
    // The directory mtime does not change, so watch files and tell the server to re-read.
    const snapshotWatcher = vscode.workspace.createFileSystemWatcher(
        '**/config/uniyaml/{contracts/*.json,registry.json,recipes.json,universe.json,names.*.json}');
    const notifySnapshotsChanged = () => {
        send({
            jsonrpc: '2.0',
            method: 'workspace/didChangeWatchedFiles',
            params: { changes: [] }
        });
    };
    context.subscriptions.push(
        snapshotWatcher,
        snapshotWatcher.onDidCreate(notifySnapshotsChanged),
        snapshotWatcher.onDidChange(notifySnapshotsChanged),
        snapshotWatcher.onDidDelete(notifySnapshotsChanged));

    vscode.window.onDidChangeActiveTextEditor((editor) => {
        refreshInlineIcons(editor);
    }, null, context.subscriptions);
    vscode.workspace.onDidChangeTextDocument((event) => {
        const editor = vscode.window.activeTextEditor;
        if (editor && editor.document === event.document) {
            scheduleInlineIcons(editor);
        }
    }, null, context.subscriptions);

    // Documents already open at activation must be synced, or the first diagnostics are missing.
    vscode.workspace.textDocuments.forEach((document) => {
        if (isUniYamlDocument(document)) {
            savedTexts.set(document.uri.toString(), document.getText());
            openDocument(document);
        }
    });
    refreshInlineIcons(vscode.window.activeTextEditor);
}

function deactivate() {
    if (server) {
        server.kill();
        server = null;
    }
}

module.exports = { activate, deactivate };
