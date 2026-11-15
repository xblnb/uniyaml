import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** LSP 冒烟测试客户端：启动语言服务器，发 initialize + didOpen，校验诊断。 */
public final class LspProbe {

    public static void main(String[] args) throws Exception {
        String java = System.getProperty("java.home") + "/bin/java";
        String classpath = System.getProperty("java.class.path");

        ProcessBuilder builder = new ProcessBuilder(java, "-Dfile.encoding=UTF-8",
                "-cp", classpath, "com.uniyaml.lsp.LspMain");
        builder.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process process = builder.start();
        System.out.println("spawned " + process.pid() + " cmd=" + String.join(" ", builder.command()));
        System.out.flush();

        try {
            send(process.getOutputStream(),
                    "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
            System.out.println("sent initialize");
            System.out.flush();
            String init = read(process.getInputStream());
            boolean initOk = init != null && init.contains("textDocumentSync");

            String text = "log: \"ok\"\nitems:\n  uniyaml:x:\n    texture: minecraft:item/stick\n    bogus: 1\n";
            String escaped = escape(text);
            String didOpen = "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{"
                    + "\"textDocument\":{\"uri\":\"file:///E:/Uniyaml/scripts/probe.yaml\","
                    + "\"text\":\"" + escaped + "\"}}}";
            send(process.getOutputStream(), didOpen);
            String published = read(process.getInputStream());
            boolean diagOk = published != null && published.contains("UY002")
                    && published.contains("bogus");

            String codeAction = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"textDocument/codeAction\","
                    + "\"params\":{\"textDocument\":{\"uri\":\"file:///E:/Uniyaml/scripts/probe.yaml\"},"
                    + "\"range\":{\"start\":{\"line\":1,\"character\":0},\"end\":{\"line\":1,\"character\":5}},"
                    + "\"context\":{\"diagnostics\":["
                    + "{\"code\":\"UY042\",\"range\":{\"start\":{\"line\":1,\"character\":4},"
                    + "\"end\":{\"line\":1,\"character\":20}},\"message\":\"删除配方后物品失去来源\"},"
                    + "{\"code\":\"UY043\",\"range\":{\"start\":{\"line\":0,\"character\":0},"
                    + "\"end\":{\"line\":0,\"character\":3}},\"message\":\"新增配方形成了循环依赖: A ⇄ B\"}"
                    + "]}}}";
            send(process.getOutputStream(), codeAction);
            String actions = read(process.getInputStream());
            boolean orphanFix = actions != null && actions.contains("allow_orphans: true");
            boolean cycleFix = actions != null && actions.contains("allowed_cycles")
                    && actions.contains("A, B");

            System.out.println("code action UY042 : " + (orphanFix ? "OK" : "FAILED"));
            System.out.println("code action UY043 : " + (cycleFix ? "OK" : "FAILED"));
            System.out.println("initialize response : " + (initOk ? "OK" : "FAILED"));
            System.out.println("diagnostics (UY002): " + (diagOk ? "OK" : "FAILED"));
            if (!diagOk) {
                System.out.println(published);
            }

            send(process.getOutputStream(), "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"shutdown\"}");
            read(process.getInputStream());
            send(process.getOutputStream(), "{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");

            if (!(initOk && diagOk && orphanFix && cycleFix)) {
                System.exit(1);
            }
        } finally {
            process.destroyForcibly();
        }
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
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\r", "");
    }

    private LspProbe() {
    }
}
