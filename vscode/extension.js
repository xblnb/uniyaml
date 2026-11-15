// UniYAML VS Code 扩展：零依赖，直接和 Java 语言服务器做 JSON-RPC。
const vscode = require('vscode');
const cp = require('child_process');
const path = require('path');
const discover = require('./discover');

let server = null;
let diagnostics = null;
let buffer = Buffer.alloc(0);
let nextId = 1;
const pending = new Map();

function config() {
    return vscode.workspace.getConfiguration('uniyaml');
}

function workspaceRoot() {
    const folder = vscode.workspace.workspaceFolders && vscode.workspace.workspaceFolders[0];
    return folder ? folder.uri.fsPath : '';
}

/** 允许设置里写 ${workspaceFolder}，避免提交机器相关的绝对路径。 */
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
        const id = nextId++;
        pending.set(id, resolve);
        send({ jsonrpc: '2.0', id, method, params });
    });
}

function activeDocumentPath() {
    return (vscode.window.activeTextEditor && vscode.window.activeTextEditor.document.fileName) || '';
}

/**
 * 语言服务器的 classpath：显式设置 > serverJar > 自动在 mods 目录里找。
 * 最后一条是给玩家的零配置路径——mod jar 里已经内嵌了 SnakeYAML 和 LSP 类。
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

/** 工程根：显式设置 > 从文件路径推 <instance> > 工作区目录。 */
function resolveRoot(documentPath) {
    const explicit = resolveSetting(config().get('root'));
    if (explicit) {
        return explicit;
    }
    return discover.instanceRootFrom(documentPath || activeDocumentPath()) || workspaceRoot();
}

function promptForJar() {
    vscode.window.showWarningMessage(
        'UniYAML: 没找到 uniyaml-*.jar。把扩展设置里的 serverJar 指向 mods 里的 uniyaml jar 即可。',
        '选择 jar 文件'
    ).then(async (choice) => {
        if (choice !== '选择 jar 文件') {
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
    const java = config().get('javaPath') || 'java';
    const root = resolveRoot(documentPath);
    const args = ['-Dfile.encoding=UTF-8', '-cp', classpath, 'com.uniyaml.lsp.LspMain'];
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
    server.on('error', (error) => {
        vscode.window.showErrorMessage(`UniYAML: 无法启动 Java 语言服务器（${java}）：${error.message}`);
    });
    server.stderr.on('data', (chunk) => console.error('[uniyaml-lsp]', chunk.toString()));
    server.stdout.on('data', (chunk) => onData(chunk));
    server.on('exit', (code) => {
        console.warn('[uniyaml] 语言服务器退出', code);
        server = null;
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
            console.error('[uniyaml] 解析消息失败', error);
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
    const uri = vscode.Uri.parse(params.uri);
    const items = (params.diagnostics || []).map((item) => {
        const diagnostic = new vscode.Diagnostic(toRange(item.range), item.message,
            item.severity === 1 ? vscode.DiagnosticSeverity.Error : vscode.DiagnosticSeverity.Warning);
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

function isUniYamlDocument(document) {
    const normalized = document.fileName.replace(/\\/g, '/').toLowerCase();
    if (document.fileName.toLowerCase().endsWith('.uyaml')) {
        return true;
    }
    if (normalized.includes('/uniyaml/')) {
        return true;
    }
    if (!normalized.endsWith('.yaml') && !normalized.endsWith('.yml')) {
        return false;
    }
    return config().get('allYaml') === true;
}

function documentId(document) {
    return document.uri.toString();
}

function openDocument(document) {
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

/** 把 UY042/UY043 变成"一键接受影响"的快速修复。 */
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
            return fix;
        });
    }
};

function activate(context) {
    diagnostics = vscode.languages.createDiagnosticCollection('uniyaml');
    context.subscriptions.push(diagnostics);

    // 只在本工作区确实有 UniYAML 文件时才启动（打开无关 YAML 时不打扰）
    const initial = vscode.workspace.textDocuments.find(isUniYamlDocument);
    if (initial) {
        start(context, initial);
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

    context.subscriptions.push(
        vscode.languages.registerCodeActionsProvider({ language: 'yaml' }, codeActionProvider, {
            providedCodeActionKinds: [vscode.CodeActionKind.QuickFix]
        })
    );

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
        start(context, document);
        if (server) {
            openDocument(document);
        }
    }, null, context.subscriptions);

    vscode.workspace.onDidChangeTextDocument((event) => sync(event.document), null, context.subscriptions);
    vscode.workspace.onDidSaveTextDocument((document) => sync(document), null, context.subscriptions);

    // 激活时已经打开的文档也要同步一次，否则第一次没有诊断
    vscode.workspace.textDocuments.forEach((document) => {
        if (isUniYamlDocument(document)) {
            openDocument(document);
        }
    });
}

function deactivate() {
    if (server) {
        server.kill();
        server = null;
    }
}

module.exports = { activate, deactivate };
