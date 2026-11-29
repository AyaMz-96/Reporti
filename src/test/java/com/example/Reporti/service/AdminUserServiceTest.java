package com.example.Reporti.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdminUserServiceTest {

    @Test
    void supabaseAvailabilityErrorsAreNotReportedAsInvalidTokens() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/auth/v1/user", exchange -> {
            byte[] body = "{\"message\":\"upstream unavailable\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(HttpStatus.BAD_GATEWAY.value(), body.length);
            try (var response = exchange.getResponseBody()) {
                response.write(body);
            }
        });
        server.start();

        try {
            AdminUserService service = new AdminUserService(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "test-key");

            ResponseStatusException error = assertThrows(
                    ResponseStatusException.class,
                    () -> service.requireAdmin("Bearer user-token"));

            assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        } finally {
            server.stop(0);
        }
    }
}
