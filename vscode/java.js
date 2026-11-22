// Java lookup: the VS Code process may lack PATH/JAVA_HOME (desktop launches).
// Order: setting -> JAVA_HOME -> PATH -> common install dirs -> shallow drive scan.
const fs = require('fs');
const path = require('path');
const cp = require('child_process');

function isWindows(platform) {
    return (platform || process.platform) === 'win32';
}

function executableName(platform) {
    return isWindows(platform) ? 'java.exe' : 'java';
}

function valid(file) {
    try {
        return !!file && fs.statSync(file).isFile();
    } catch {
        return false;
    }
}

function fromHome(home, platform) {
    if (!home) {
        return null;
    }
    const candidate = path.join(home, 'bin', executableName(platform));
    return valid(candidate) ? candidate : null;
}

function fromPath(env, platform) {
    const delimiter = isWindows(platform) ? ';' : ':';
    const dirs = String(env.PATH || env.Path || '').split(delimiter).filter(Boolean);
    for (const dir of dirs) {
        const candidate = path.join(dir, executableName(platform));
        if (valid(candidate)) {
            return candidate;
        }
    }
    return null;
}

function fromWhere(platform) {
    try {
        const tool = isWindows(platform) ? 'where.exe' : 'which';
        const output = cp.execFileSync(tool, ['java'], {
            encoding: 'utf8',
            timeout: 3000,
            windowsHide: true,
            stdio: ['ignore', 'pipe', 'ignore']
        });
        for (const line of output.split(/\r?\n/)) {
            if (valid(line.trim())) {
                return line.trim();
            }
        }
    } catch {
        // No where/which or nothing found: fall through to directory scanning.
    }
    return null;
}

function commonRoots(platform) {
    if (!isWindows(platform)) {
        return ['/usr/lib/jvm', '/Library/Java/JavaVirtualMachines'];
    }
    const roots = [
        'C:\\Program Files\\Java',
        'C:\\Program Files\\Eclipse Adoptium',
        'C:\\Program Files\\Microsoft',
        'C:\\Program Files\\Zulu',
        'C:\\Program Files\\BellSoft',
        'C:\\Program Files\\Amazon Corretto',
        'C:\\Program Files\\Semeru',
        'C:\\Program Files\\GraalVM',
        path.join(process.env.LOCALAPPDATA || '', 'Programs', 'Eclipse Adoptium')
    ];
    return roots.filter(Boolean);
}

function scanRoot(root, platform) {
    let entries;
    try {
        entries = fs.readdirSync(root, { withFileTypes: true });
    } catch {
        return null;
    }
    const names = entries
        .filter((entry) => entry.isDirectory())
        .map((entry) => entry.name)
        .filter((name) => /jdk|java|temurin|zulu|graal|corretto|semeru/i.test(name))
        .sort()
        .reverse();
    for (const name of names) {
        const found = fromHome(path.join(root, name), platform);
        if (found) {
            return found;
        }
    }
    return null;
}

// Non-standard installs (e.g. E:\jdk-21) are found by a shallow drive scan, not recursion.
function scanDrives(platform) {
    if (!isWindows(platform)) {
        return null;
    }
    for (let code = 67; code <= 90; code++) {
        const drive = String.fromCharCode(code) + ':\\';
        let entries;
        try {
            entries = fs.readdirSync(drive, { withFileTypes: true });
        } catch {
            continue;
        }
        const names = entries
            .filter((entry) => entry.isDirectory())
            .map((entry) => entry.name)
            .filter((name) => /^(jdk|java|graal|zulu|temurin)/i.test(name))
            .sort()
            .reverse();
        for (const name of names) {
            const base = path.join(drive, name);
            const direct = fromHome(base, platform);
            if (direct) {
                return direct;
            }
            // Handles the extra version directory, e.g. E:\jdk-21\jdk-21.0.12.1+1\bin\java.exe.
            try {
                for (const child of fs.readdirSync(base, { withFileTypes: true })) {
                    if (child.isDirectory()) {
                        const nested = fromHome(path.join(base, child.name), platform);
                        if (nested) {
                            return nested;
                        }
                    }
                }
            } catch {
                // No permission or removed: keep looking.
            }
        }
    }
    return null;
}

function resolveJava(explicit, options) {
    const opts = options || {};
    const platform = opts.platform || process.platform;
    const env = opts.env || process.env;
    if (explicit && explicit !== 'java') {
        const expanded = explicit.replace(/%([^%]+)%/g, (_, name) => env[name] || '');
        if (valid(expanded)) {
            return { path: expanded, source: 'setting' };
        }
    }
    const home = fromHome(env.JAVA_HOME, platform);
    if (home) {
        return { path: home, source: 'JAVA_HOME' };
    }
    const pathHit = fromPath(env, platform);
    if (pathHit) {
        return { path: pathHit, source: 'PATH' };
    }
    const whereHit = fromWhere(platform);
    if (whereHit) {
        return { path: whereHit, source: 'where' };
    }
    for (const root of commonRoots(platform)) {
        const found = scanRoot(root, platform);
        if (found) {
            return { path: found, source: 'common root' };
        }
    }
    const driveHit = scanDrives(platform);
    if (driveHit) {
        return { path: driveHit, source: 'drive scan' };
    }
    return null;
}

module.exports = { resolveJava };
