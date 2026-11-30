import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class Main {
    static record Task(int id, String title, boolean done) {}

    static class Store {
        private final AtomicInteger seq = new AtomicInteger(1);
        private final Map<Integer, Task> tasks = new ConcurrentHashMap<>();

        Task create(String title) {
            int id = seq.getAndIncrement();
            Task t = new Task(id, title, false);
            tasks.put(id, t);
            return t;
        }

        List<Task> list() {
            return new ArrayList<>(tasks.values());
        }

        Task updateDone(int id, boolean done) {
            Task t = tasks.get(id);
            if (t == null) return null;
            Task updated = new Task(id, t.title, done);
            tasks.put(id, updated);
            return updated;
        }

        boolean delete(int id) {
            return tasks.remove(id) != null;
        }
    }

    public static void main(String[] args) throws Exception {
        Store store = new Store();
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/tasks", ex -> handleTasks(ex, store));
        server.createContext("/tasks/", ex -> handleTaskById(ex, store));
        server.setExecutor(null);
        server.start();
        System.out.println("Listening on http://localhost:8080");
    }

    static void handleTasks(HttpExchange ex, Store store) throws IOException {
        try {
            if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
                String body = readBody(ex);
                String title = extractString(body, "title");
                if (title == null || title.trim().isEmpty()) {
                    writeJson(ex, 400, "{\"error\":\"title required\"}");
                    return;
                }
                Task created = store.create(title.trim());
                writeJson(ex, 201, taskToJson(created));
                return;
            }

            if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
                writeJson(ex, 200, listToJson(store.list()));
                return;
            }

            writeJson(ex, 405, "{\"error\":\"method not allowed\"}");
        } finally {
            ex.close();
        }
    }

    static void handleTaskById(HttpExchange ex, Store store) throws IOException {
        try {
            Integer id = extractId(ex.getRequestURI().getPath(), "/tasks/");
            if (id == null) {
                writeJson(ex, 404, "{\"error\":\"not found\"}");
                return;
            }

            if ("PUT".equalsIgnoreCase(ex.getRequestMethod())) {
                String body = readBody(ex);
                Boolean done = extractBoolean(body, "done");
                if (done == null) {
                    writeJson(ex, 400, "{\"error\":\"done required\"}");
                    return;
                }
                Task updated = store.updateDone(id, done);
                if (updated == null) {
                    writeJson(ex, 404, "{\"error\":\"task not found\"}");
                    return;
                }
                writeJson(ex, 200, taskToJson(updated));
                return;
            }

            if ("DELETE".equalsIgnoreCase(ex.getRequestMethod())) {
                boolean ok = store.delete(id);
                if (!ok) {
                    writeJson(ex, 404, "{\"error\":\"task not found\"}");
                    return;
                }
                writeJson(ex, 204, "");
                return;
            }

            writeJson(ex, 405, "{\"error\":\"method not allowed\"}");
        } finally {
            ex.close();
        }
    }

    static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    static void writeJson(HttpExchange ex, int code, String json) throws IOException {
        byte[] bytes = json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        if (code == 204) {
            ex.sendResponseHeaders(204, -1);
            return;
        }
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    static String taskToJson(Task t) {
        return "{\"id\":" + t.id + ",\"title\":" + toJsonString(t.title) + ",\"done\":" + t.done + "}";
    }

    static String listToJson(List<Task> tasks) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        boolean first = true;
        for (Task t : tasks) {
            if (!first) sb.append(',');
            first = false;
            sb.append(taskToJson(t));
        }
        sb.append(']');
        return sb.toString();
    }

    static String toJsonString(String s) {
        String esc = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
        return "\"" + esc + "\"";
    }

    static Integer extractId(String path, String prefix) {
        if (!path.startsWith(prefix)) return null;
        String rest = path.substring(prefix.length());
        if (rest.isEmpty()) return null;
        int slash = rest.indexOf('/');
        if (slash != -1) rest = rest.substring(0, slash);
        try {
            return Integer.parseInt(rest);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String extractString(String json, String key) {
        Map<String, String> m = extractObject(json);
        return m.get(key);
    }

    static Boolean extractBoolean(String json, String key) {
        Map<String, String> m = extractObject(json);
        String v = m.get(key);
        if (v == null) return null;
        if ("true".equalsIgnoreCase(v)) return true;
        if ("false".equalsIgnoreCase(v)) return false;
        return null;
    }

    static Map<String, String> extractObject(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        if (json == null) return out;
        String s = json.trim();
        if (!s.startsWith("{") || !s.endsWith("}")) return out;
        s = s.substring(1, s.length() - 1).trim();
        if (s.isEmpty()) return out;

        List<String> pairs = splitTopLevel(s);
        for (String p : pairs) {
            int colon = p.indexOf(':');
            if (colon == -1) continue;
            String k = p.substring(0, colon).trim();
            String v = p.substring(colon + 1).trim();
            String key = unquote(k);
            String val = unquoteOrRaw(v);
            if (key != null) out.put(key, val);
        }
        return out;
    }

    static List<String> splitTopLevel(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        boolean escape = false;
        int depth = 0;

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inQuotes) {
                cur.append(c);
                if (escape) {
                    escape = false;
                    continue;
                }
                if (c == '\\') {
                    escape = true;
                    continue;
                }
                if (c == '"') inQuotes = false;
                continue;
            }

            if (c == '"') {
                inQuotes = true;
                cur.append(c);
                continue;
            }

            if (c == '{' || c == '[') depth++;
            if (c == '}' || c == ']') depth = Math.max(0, depth - 1);

            if (c == ',' && depth == 0) {
                out.add(cur.toString().trim());
                cur.setLength(0);
                continue;
            }
            cur.append(c);
        }

        String tail = cur.toString().trim();
        if (!tail.isEmpty()) out.add(tail);
        return out;
    }

    static String unquote(String s) {
        String t = s.trim();
        if (t.length() < 2) return null;
        if (t.charAt(0) != '"' || t.charAt(t.length() - 1) != '"') return null;
        return t.substring(1, t.length() - 1).replace("\\\"", "\"").replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t").replace("\\\\", "\\");
    }

    static String unquoteOrRaw(String v) {
        String t = v.trim();
        if (t.startsWith("\"") && t.endsWith("\"")) return unquote(t);
        int end = 0;
        while (end < t.length() && !Character.isWhitespace(t.charAt(end)) && t.charAt(end) != ',' && t.charAt(end) != '}' && t.charAt(end) != ']') end++;
        return t.substring(0, end);
    }
}
