import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Latency probe for the language server: measures didOpen/didChange -> publishDiagnostics.
 *
 * <pre>
 *   java -cp build/libs/uniyaml-0.1.0.jar tools/LspLatency.java  (single-file launcher)
 * </pre>
 *
 * The budget we care about is the editor path: keystroke -> squiggles under 100 ms.
 */
public final class LspLatency {

    public static void main(String[] args) throws Exception {
        String java = System.getProperty("java.home") + "/bin/java";
        String classpath = System.getProperty("java.class.path");
        String root = args.length > 0 ? args[0] : "runs/server";

        ProcessBuilder builder = new ProcessBuilder(java, "-Dfile.encoding=UTF-8",
                "-cp", classpath, "com.uniyaml.lsp.LspMain", "--root", root);
        builder.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process process = builder.start();

        boolean allOk = true;
        try {
            send(process.getOutputStream(), "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
            read(process.getInputStream());

            for (int size : new int[]{10, 200}) {
                String uri = "file:///" + Path.of(root).toAbsolutePath().toString().replace('\\', '/')
                        + "/config/uniyaml/scripts/probe_" + size + ".yaml";
                long cold = 0;
                List<Long> warm = new ArrayList<>();

                long started = System.nanoTime();
                send(process.getOutputStream(), didOpen(uri, document(size, 1)));
                String published = read(process.getInputStream());
                cold = (System.nanoTime() - started) / 1_000_000;
                if (published == null || !published.contains("publishDiagnostics")) {
                    System.out.println("no diagnostics published (size " + size + ")");
                    System.exit(1);
                }

                for (int i = 2; i <= 21; i++) {
                    long start = System.nanoTime();
                    send(process.getOutputStream(), didChange(uri, document(size, i)));
                    read(process.getInputStream());
                    warm.add((System.nanoTime() - start) / 1_000_000);
                }

                Collections.sort(warm);
                long p95 = warm.get((int) Math.floor(warm.size() * 0.95));
                System.out.println("recipes=" + size + " · didOpen " + cold + " ms · didChange min "
                        + warm.get(0) + " ms · median " + warm.get(warm.size() / 2) + " ms · p95 "
                        + p95 + " ms · max " + warm.get(warm.size() - 1) + " ms");
                allOk &= cold < 1000 && p95 < 100;
            }

            send(process.getOutputStream(), "{\"jsonrpc\":\"2.0\",\"id\":99,\"method\":\"shutdown\"}");
            read(process.getInputStream());
        } finally {
            process.destroyForcibly();
        }

        System.out.println("budget (p95 < 100 ms): " + (allOk ? "OK" : "FAILED"));
        if (!allOk) {
            System.exit(1);
        }
    }

    /** A realistic file: ten smelting recipes plus one removal rule. */
    private static String document(int count, int variant) {
        StringBuilder text = new StringBuilder("recipes:\n");
        for (int i = 0; i < count; i++) {
            text.append("  uniyaml:demo_smelt_").append(i).append(":\n")
                    .append("    type: minecraft:smelting\n")
                    .append("    ingredient: {item: minecraft:iron_ore}\n")
                    .append("    result: {id: minecraft:iron_ingot, count: ").append(variant).append("}\n")
                    .append("    experience: 0.1\n")
                    .append("    cookingtime: 100\n");
        }
        text.append("recipe_remove:\n  - id: minecraft:torch\n");
        return text.toString();
    }

    private static String didOpen(String uri, String text) {
        return "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\",\"languageId\":\"yaml\","
                + "\"version\":1,\"text\":\"" + escape(text) + "\"}}}";
    }

    private static String didChange(String uri, String text) {
        return "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didChange\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\",\"version\":2},"
                + "\"contentChanges\":[{\"text\":\"" + escape(text) + "\"}]}}";
    }

    private static void send(OutputStream out, String json) throws Exception {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        out.write(("Content-Length: " + bytes.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }

    private static String read(InputStream in) throws Exception {
        int length = -1;
        StringBuilder header = new StringBuilder();
        while (true) {
            int b = in.read();
            if (b < 0) {
                return null;
            }
            if (b == '\n') {
                String line = header.toString().trim();
                header.setLength(0);
                if (line.isEmpty()) {
                    break;
                }
                if (line.toLowerCase().startsWith("content-length:")) {
                    length = Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
                }
                continue;
            }
            if (b != '\r') {
                header.append((char) b);
            }
        }
        if (length < 0) {
            return null;
        }
        byte[] body = new byte[length];
        int read = 0;
        while (read < length) {
            int n = in.read(body, read, length - read);
            if (n < 0) {
                return null;
            }
            read += n;
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "");
    }

    private LspLatency() {
    }
}
