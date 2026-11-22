// Plain-Node discovery: no vscode dependency, so tests can run it directly.
//
// Goal: a player who only installed the mod and opened VS Code anywhere should not
// need a classpath: walk up to config/uniyaml, then look in the sibling mods/*.jar.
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

/** <instance>/config/uniyaml/scripts/x.yaml -> <instance>, empty when not found. */
function instanceRootFrom(filePath) {
    if (!filePath) {
        return '';
    }
    const normalized = String(filePath).replace(/\\/g, '/');
    const marker = '/config/uniyaml/';
    const index = normalized.toLowerCase().indexOf(marker);
    return index < 0 ? '' : normalized.slice(0, index);
}

/** Candidate directories that may hold the mod jar, in priority order. */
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

/** @return the jar path, or an empty string when none was found */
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
