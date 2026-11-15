// 纯 Node 的定位逻辑：不依赖 vscode 模块，方便用 node 直接跑测试。
//
// 目标：玩家只装了 mod、把 VS Code 打开在游戏目录（或任意位置），也不需要手填
// classpath —— 从当前 YAML 的路径向上找 config/uniyaml，再找同级的 mods/*.jar。
const fs = require('fs');
const os = require('os');
const path = require('path');

const JAR = /^uniyaml-.*\.jar$/i;

function jarsIn(dir) {
    try {
        return fs.readdirSync(dir)
            .filter((name) => JAR.test(name))
            .map((name) => path.join(dir, name))
            .sort((a, b) => {
                try {
                    return fs.statSync(b).mtimeMs - fs.statSync(a).mtimeMs;
                } catch {
                    return b.localeCompare(a);
                }
            });
    } catch {
        return [];
    }
}

/** <instance>/config/uniyaml/scripts/x.yaml -> <instance>（找不到返回空串）。 */
function instanceRootFrom(filePath) {
    if (!filePath) {
        return '';
    }
    const normalized = String(filePath).replace(/\\/g, '/');
    const marker = '/config/uniyaml/';
    const index = normalized.toLowerCase().indexOf(marker);
    return index < 0 ? '' : normalized.slice(0, index);
}

/** 按优先级列出可能放着 mod jar 的目录。 */
function candidateDirs(options) {
    const out = [];
    const root = instanceRootFrom(options.documentPath);
    if (root) {
        out.push(path.join(root, 'mods'), root, path.join(root, '..', 'mods'));
    }
    if (options.workspaceFolder) {
        out.push(path.join(options.workspaceFolder, 'mods'), options.workspaceFolder);
    }
    const home = options.home || os.homedir();
    const appData = process.env.APPDATA || path.join(home, 'AppData', 'Roaming');
    out.push(path.join(home, '.minecraft', 'mods'));
    out.push(path.join(appData, '.minecraft', 'mods'));
    return [...new Set(out)];
}

/** 返回找到的 jar 路径；找不到返回空串。 */
function findServerJar(options) {
    for (const dir of candidateDirs(options || {})) {
        const jars = jarsIn(dir);
        if (jars.length) {
            return jars[0];
        }
    }
    return '';
}

module.exports = { instanceRootFrom, findServerJar, candidateDirs, jarsIn };
