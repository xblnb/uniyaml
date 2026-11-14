// UniYAML VS Code 扩展：零依赖，直接和 Java 语言服务器做 JSON-RPC。
const vscode = require('vscode');
const cp = require('child_process');

let server = null;
let diagnostics = null;
let buffer = Buffer.alloc(0);
let nextId = 1;

function config() {
    return vscode.workspace.getConfiguration('uniyaml');
}

function rootPath() {
    const configured = config().get('root');
    if (configured) {
        return configured;
    }
    const folder = vscode.workspace.workspaceFolders && vscode.workspace.workspaceFolders[0];
    return folder ? folder.uri.fsPath : '';
}

function send(message) {
    if (!server) {
        return;
    }
    const body = Buffer.from(JSON.stringify(message), 'utf8');
    server.stdin.write(`Content-Length: ${body.length}\r\n\r\n`);
    server.stdin.write(body);
}

function start(context) {
    const classpath = config().get('lspClasspath');
    if (!classpath) {
        vscode.window.showWarningMessage('UniYAML: 请先设置 uniyaml.lspClasspath（见 README 的 VS Code 一节）');
        return;
    }
    const java = config().get('javaPath') || 'java';
    const root = rootPath();
    const args = ['-Dfile.encoding=UTF-8', '-cp', classpath, 'com.uniyaml.lsp.LspMain'];
    if (root) {
        args.push('--root', root);
    }

    server = cp.spawn(java, args, { stdio: ['pipe', 'pipe', 'pipe'] });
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
    }
}

function applyDiagnostics(params) {
    const uri = vscode.Uri.parse(params.uri);
    const items = (params.diagnostics || []).map((item) => {
        const range = new vscode.Range(
            item.range.start.line, item.range.start.character,
            item.range.end.line, item.range.end.character);
        const severity = item.severity === 1
            ? vscode.DiagnosticSeverity.Error
            : vscode.DiagnosticSeverity.Warning;
        const diagnostic = new vscode.Diagnostic(range, item.message, severity);
        diagnostic.code = item.code;
        diagnostic.source = 'uniyaml';
        return diagnostic;
    });
    diagnostics.set(uri, items);
}

function isUniYamlDocument(document) {
    if (document.languageId !== 'yaml' && !document.fileName.endsWith('.uyaml')) {
        return false;
    }
    const normalized = document.fileName.replace(/\\/g, '/');
    return normalized.includes('/uniyaml/') || normalized.endsWith('.uyaml');
}

function activate(context) {
    diagnostics = vscode.languages.createDiagnosticCollection('uniyaml');
    context.subscriptions.push(diagnostics);
    start(context);

    const sync = (document) => {
        if (!server || !isUniYamlDocument(document)) {
            return;
        }
        send({
            jsonrpc: '2.0',
            method: 'textDocument/didChange',
            params: {
                textDocument: { uri: document.uri.toString() },
                contentChanges: [{ text: document.getText() }]
            }
        });
    };

    vscode.workspace.onDidOpenTextDocument((document) => {
        if (server && isUniYamlDocument(document)) {
            send({
                jsonrpc: '2.0',
                method: 'textDocument/didOpen',
                params: {
                    textDocument: {
                        uri: document.uri.toString(),
                        languageId: 'yaml',
                        version: document.version,
                        text: document.getText()
                    }
                }
            });
        }
    }, null, context.subscriptions);

    vscode.workspace.onDidChangeTextDocument((event) => sync(event.document), null, context.subscriptions);
    vscode.workspace.onDidSaveTextDocument((document) => sync(document), null, context.subscriptions);
}

function deactivate() {
    if (server) {
        server.kill();
        server = null;
    }
}

module.exports = { activate, deactivate };
