package com.jinesh.orders;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Orders service (Java 17, JDK built-in HTTP server — zero dependencies).
 *
 * Endpoints:
 *   GET  /health          -> {"status":"UP","service":"orders"}
 *   GET  /api/orders      -> list orders (in-memory)
 *   POST /api/orders      -> create order, body: {"productId":1,"quantity":2}
 */
public class OrdersApplication {

    private static final AtomicLong SEQUENCE = new AtomicLong(1000);
    private static final List<String> ORDERS = new CopyOnWriteArrayList<>();

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newFixedThreadPool(10));

        server.createContext("/health", ex ->
                sendJson(ex, 200, "{\"status\":\"UP\",\"service\":\"orders\"}"));
        server.createContext("/api/orders/health", ex ->
                sendJson(ex, 200, "{\"status\":\"UP\",\"service\":\"orders\"}"));

        server.createContext("/api/orders", ex -> {
            if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                int productId = extractInt(body, "productId", 0);
                int quantity = extractInt(body, "quantity", 1);
                long orderId = SEQUENCE.incrementAndGet();
                String order = "{\"orderId\":" + orderId
                        + ",\"productId\":" + productId
                        + ",\"quantity\":" + quantity
                        + ",\"status\":\"PLACED\"}";
                ORDERS.add(order);
                sendJson(ex, 201, order);
            } else {
                sendJson(ex, 200, "{\"orders\":[" + String.join(",", ORDERS) + "]}");
            }
        });

        server.createContext("/", ex ->
                sendJson(ex, 404, "{\"error\":\"not found\"}"));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(2)));
        server.start();
        System.out.println("orders service listening on :" + port);
    }

    /** Minimal int extraction from a flat JSON body (demo-grade parsing). */
    private static int extractInt(String json, String key, int fallback) {
        int i = json.indexOf("\"" + key + "\"");
        if (i < 0) return fallback;
        int colon = json.indexOf(':', i);
        if (colon < 0) return fallback;
        StringBuilder num = new StringBuilder();
        for (int j = colon + 1; j < json.length(); j++) {
            char c = json.charAt(j);
            if (Character.isDigit(c) || (c == '-' && num.length() == 0)) num.append(c);
            else if (num.length() > 0) break;
        }
        try {
            return Integer.parseInt(num.toString());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void sendJson(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
