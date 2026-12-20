import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

public class SmartParkServer {
    private static final int DEFAULT_PORT = 8080;
    private static Path webRoot;
    private static int activePort = DEFAULT_PORT;
    private static ParkingManager manager;

    public static void main(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0].trim());
                if (port < 1 || port > 65535) {
                    System.err.println("Invalid port: " + args[0] + ". Must be between 1 and 65535.");
                    System.exit(1);
                }
            } catch (NumberFormatException ex) {
                System.err.println("Invalid port number: " + args[0]);
                System.exit(1);
            }
        }

        webRoot = resolveWebRoot();
        if (!Files.isDirectory(webRoot) || !Files.exists(webRoot.resolve("index.html"))) {
            System.err.println("ERROR: Could not locate web/index.html (checked from working directory and class path).");
            System.err.println("Resolved path: " + webRoot);
            System.exit(1);
        }

        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
        } catch (BindException ex) {
            System.err.println("ERROR: Port " + port + " is already in use.");
            System.err.println("Stop the process using port " + port + " or start on another port, e.g.:");
            System.err.println("  java -cp \"bin;lib\\*\" SmartParkServer " + (port < 65535 ? port + 1 : 8081));
            System.exit(2);
            return;
        }

        activePort = port;
        manager = new ParkingManager();

        server.createContext("/api/", SmartParkServer::handleApi);
        server.createContext("/", SmartParkServer::handleStatic);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (manager != null) manager.shutdown();
            server.stop(0);
        }));

        server.start();
        System.out.println("====================================================");
        System.out.println("  SmartPark Java OOP Server running at:");
        System.out.println("  http://localhost:" + port);
        System.out.println("  Web root: " + webRoot);
        System.out.println("  Database: " + manager.getDatabaseStatus().get("message"));
        System.out.println("  Timer Thread: Active (ScheduledExecutorService)");
        System.out.println("====================================================");
    }

    private static Path resolveWebRoot() {
        Path cwdWeb = Paths.get("web").toAbsolutePath().normalize();
        if (Files.isDirectory(cwdWeb) && Files.exists(cwdWeb.resolve("index.html"))) {
            return cwdWeb;
        }
        try {
            Path codeLocation = Paths.get(SmartParkServer.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .toAbsolutePath().normalize();
            Path baseDir = Files.isDirectory(codeLocation) ? codeLocation : codeLocation.getParent();
            if (baseDir != null) {
                Path siblingWeb = baseDir.resolve("web").normalize();
                if (Files.isDirectory(siblingWeb) && Files.exists(siblingWeb.resolve("index.html"))) {
                    return siblingWeb;
                }
                Path parentDir = baseDir.getParent();
                if (parentDir != null) {
                    Path parentWeb = parentDir.resolve("web").normalize();
                    if (Files.isDirectory(parentWeb) && Files.exists(parentWeb.resolve("index.html"))) {
                        return parentWeb;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return cwdWeb;
    }

    private static void handleApi(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery();
        Map<String, String> params = parseQuery(query);

        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");

        if ("OPTIONS".equals(method)) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        try {
            if ("GET".equals(method) && path.equals("/api/health")) {
                Map<String, Object> health = new LinkedHashMap<>();
                health.put("status", "ok");
                health.put("app", "SmartPark");
                health.put("port", activePort);
                health.put("database", manager.getDatabaseStatus());
                sendJson(exchange, 200, health);
            } else if ("GET".equals(method) && path.equals("/api/state")) {
                sendJson(exchange, 200, manager.getDashboardSnapshot());
            } else if ("POST".equals(method) && path.equals("/api/vehicles")) {
                Map<String, String> body = readJsonBody(exchange);
                Vehicle v = manager.registerVehicle(
                    body.get("registrationNumber"),
                    body.get("ownerName"),
                    body.get("type"),
                    body.get("contactNumber")
                );
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("message", "Vehicle registered successfully.");
                res.put("registrationNumber", v.getRegistrationNumber());
                res.put("type", v.getType().name());
                sendJson(exchange, 201, res);
            } else if ("DELETE".equals(method) && path.startsWith("/api/vehicles/")) {
                String reg = URLDecoder.decode(path.substring("/api/vehicles/".length()), StandardCharsets.UTF_8);
                manager.deleteVehicle(reg);
                sendJson(exchange, 200, Map.of("message", "Vehicle removed."));
            } else if ("POST".equals(method) && path.equals("/api/park")) {
                Map<String, String> body = readJsonBody(exchange);
                int minutes = parseIntSafe(body.get("plannedDurationMinutes"), 60);
                ParkingSession s = manager.parkVehicle(
                    body.get("registrationNumber"),
                    body.get("ownerName"),
                    body.get("type"),
                    body.get("contactNumber"),
                    minutes,
                    body.get("preferredSlotId")
                );
                sendJson(exchange, 201, manager.sessionToMap(s, Instant.now()));
            } else if ("GET".equals(method) && path.equals("/api/checkout/lookup")) {
                String reg = params.getOrDefault("reg", "");
                ParkingSession s = manager.findActiveSessionByReg(reg);
                sendJson(exchange, 200, manager.sessionToMap(s, Instant.now()));
            } else if ("POST".equals(method) && path.equals("/api/checkout")) {
                Map<String, String> body = readJsonBody(exchange);
                Payment p = manager.checkoutVehicle(body.get("registrationNumber"), body.get("paymentMethod"));
                sendJson(exchange, 200, manager.paymentToMap(p));
            } else if ("POST".equals(method) && path.equals("/api/pricing/strategy")) {
                Map<String, String> body = readJsonBody(exchange);
                manager.setActiveStrategy(body.get("strategyId"));
                sendJson(exchange, 200, Map.of("message", "Pricing strategy updated."));
            } else if ("POST".equals(method) && path.equals("/api/pricing/rates")) {
                Map<String, String> body = readJsonBody(exchange);
                double rate = parseDoubleSafe(body.get("rate"), -1);
                manager.updateHourlyRate(body.get("vehicleType"), rate);
                sendJson(exchange, 200, Map.of("message", "Hourly rate updated."));
            } else if ("POST".equals(method) && path.equals("/api/slots")) {
                Map<String, String> body = readJsonBody(exchange);
                int floor = parseIntSafe(body.get("floor"), 1);
                ParkingSlot slot = manager.addSlot(
                    body.get("slotId"),
                    body.get("category"),
                    floor,
                    body.get("zone"),
                    body.get("status")
                );
                sendJson(exchange, 201, Map.of("slotId", slot.getSlotId(), "message", "Slot added."));
            } else if ("POST".equals(method) && path.startsWith("/api/slots/") && path.endsWith("/status")) {
                String id = URLDecoder.decode(path.substring("/api/slots/".length(), path.length() - "/status".length()), StandardCharsets.UTF_8);
                Map<String, String> body = readJsonBody(exchange);
                ParkingSlot slot = manager.updateSlotStatus(id, body.get("status"));
                sendJson(exchange, 200, Map.of("slotId", slot.getSlotId(), "status", slot.getStatus().name()));
            } else if ("DELETE".equals(method) && path.startsWith("/api/slots/")) {
                String id = URLDecoder.decode(path.substring("/api/slots/".length()), StandardCharsets.UTF_8);
                manager.removeSlot(id);
                sendJson(exchange, 200, Map.of("message", "Slot removed."));
            } else {
                sendJson(exchange, 404, Map.of("error", "API endpoint not found: " + method + " " + path));
            }
        } catch (ParkingException ex) {
            sendJson(exchange, ex.getStatusCode(), Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            sendJson(exchange, 500, Map.of("error", "Server error: " + ex.getMessage()));
        }
    }

    private static void handleStatic(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        String path = exchange.getRequestURI().getPath();
        if (path.equals("/") || path.isEmpty()) path = "/index.html";
        Path file = webRoot.resolve(path.substring(1)).normalize();
        if (!file.startsWith(webRoot) || !Files.exists(file) || Files.isDirectory(file)) {
            byte[] notFound = "404 Not Found".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(404, "HEAD".equals(method) ? -1 : notFound.length);
            if (!"HEAD".equals(method)) {
                try (OutputStream os = exchange.getResponseBody()) { os.write(notFound); }
            } else {
                exchange.close();
            }
            return;
        }
        String contentType = getContentType(file.toString());
        byte[] bytes = Files.readAllBytes(file);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Content-Length", String.valueOf(bytes.length));
        if ("HEAD".equals(method)) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
    }

    private static String getContentType(String fileName) {
        if (fileName.endsWith(".html")) return "text/html; charset=UTF-8";
        if (fileName.endsWith(".css")) return "text/css; charset=UTF-8";
        if (fileName.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (fileName.endsWith(".svg")) return "image/svg+xml";
        if (fileName.endsWith(".json")) return "application/json; charset=UTF-8";
        return "application/octet-stream";
    }

    private static Map<String, String> readJsonBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            return JsonUtil.parseObject(body);
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = JsonUtil.stringify(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        if (query == null || query.isEmpty()) return map;
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                map.put(
                    URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)
                );
            }
        }
        return map;
    }

    private static int parseIntSafe(String s, int fallback) {
        if (s == null) return fallback;
        try { return Integer.parseInt(s.trim()); } catch (Exception ex) { return fallback; }
    }

    private static double parseDoubleSafe(String s, double fallback) {
        if (s == null) return fallback;
        try { return Double.parseDouble(s.trim()); } catch (Exception ex) { return fallback; }
    }
}
