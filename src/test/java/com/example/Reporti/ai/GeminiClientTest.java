package com.example.Reporti.ai;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeminiClientTest {

    private static final String ANSWER = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"ok\\\":true}\"}]}}]}";

    @Test
    void withoutAnApiKeyItIsNotConfiguredAndRefusesToCall() {
        GeminiClient client = new GeminiClient(" ", "model", "http://127.0.0.1:1", 5);
        assertFalse(client.isConfigured());
        assertThrows(GeminiClient.GeminiException.class, () -> client.generateJson("a", "b"));
    }

    @Test
    void sendsTheKeyInTheHeaderAndRetriesOnceWhenRateLimited() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> key = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/test-model:generateContent", exchange -> {
            key.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            boolean first = calls.incrementAndGet() == 1;
            byte[] response = (first ? "{\"error\":\"slow down\"}" : ANSWER).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(first ? 429 : 200, response.length);
            try (var out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        try {
            GeminiClient client = new GeminiClient("secret-key", "test-model",
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta", 10);

            String text = client.generateJson("SYSTEM", "USER TEXT");

            assertEquals("{\"ok\":true}", text);
            assertEquals(2, calls.get());
            assertEquals("secret-key", key.get());
            assertTrue(body.get().contains("USER TEXT"));
            assertTrue(body.get().contains("application/json"));
            assertFalse(body.get().contains("secret-key"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aBlockedAnswerBecomesAGeminiException() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] response = "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        try {
            GeminiClient client = new GeminiClient("k", "m", "http://127.0.0.1:" + server.getAddress().getPort(), 5);
            assertThrows(GeminiClient.GeminiException.class, () -> client.generateJson("a", "b"));
        } finally {
            server.stop(0);
        }
    }
}
