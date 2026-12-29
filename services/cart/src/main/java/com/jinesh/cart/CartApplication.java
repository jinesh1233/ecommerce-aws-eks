package com.jinesh.cart;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Cart service (Java 17, JDK built-in HTTP server — zero dependencies).
 *
 * Endpoints:
 *   GET  /health           -> {"status":"UP","service":"cart"}
 *   GET  /api/cart/items   -> current cart contents (in-memory)
 *   POST /api/cart/items   -> add item, body: {"productId":1,"quantity":2}
 *
 * In production this would be Spring Boot + DynamoDB/Redis; the
 * container, probes and Kubernetes wiring stay identical.
 */
public class CartApplication {

    private static final Map<Integer, Integer> CART = new ConcurrentHashMap<>();

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newFixedThreadPool(10));

        server.createContext("/health", ex ->
                sendJson(ex, 200, "{\"status\":\"UP\",\"service\":\"cart\"}"));
        server.createContext("/api/cart/health", ex ->
                sendJson(ex, 200, "{\"status\":\"UP\",\"service\":\"cart\"}"));

        server.createContext("/api/cart/items", ex -> {
            if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                int productId = extractInt(body, "productId", 0);
                int quantity = extractInt(body, "quantity", 1);
                if (productId <= 0) {
                    sendJson(ex, 400, "{\"error\":\"productId is required\"}");
                    return;
                }
                CART.merge(productId, quantity, Integer::sum);
                sendJson(ex, 201, "{\"message\":\"added\",\"productId\":" + productId
                        + ",\"quantityInCart\":" + CART.get(productId) + "}");
            } else {
                StringBuilder sb = new StringBuilder("{\"items\":[");
                boolean first = true;
                for (Map.Entry<Integer, Integer> e : CART.entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    sb.append("{\"productId\":").append(e.getKey())
                      .append(",\"quantity\":").append(e.getValue()).append('}');
                }
                sb.append("]}");
                sendJson(ex, 200, sb.toString());
            }
        });

        server.createContext("/", ex ->
                sendJson(ex, 404, "{\"error\":\"not found\"}"));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(2)));
        server.start();
        System.out.println("cart service listening on :" + port);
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
