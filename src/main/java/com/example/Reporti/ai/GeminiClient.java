package com.example.Reporti.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal client for the Gemini API (generateContent, REST). It asks for a JSON answer and returns
 * the raw JSON text; callers parse and validate it.
 *
 * The API key is read from GEMINI_API_KEY (see application.properties / .env) and is only ever sent
 * in the x-goog-api-key header - it is never logged.
 */
@Service
public class GeminiClient {

    /** Any failure talking to Gemini (not configured, network, quota, blocked, unreadable answer). */
    public static class GeminiException extends RuntimeException {
        public GeminiException(String message) {
            super(message);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final Duration timeout;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final JsonMapper mapper = JsonMapper.builder().build();

    public GeminiClient(
            @Value("${gemini.api-key:}") String apiKey,
            @Value("${gemini.model:gemini-3.5-flash-lite}") String model,
            @Value("${gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
            @Value("${gemini.timeout-seconds:20}") int timeoutSeconds) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeout = Duration.ofSeconds(Math.max(5, timeoutSeconds));
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    public String model() {
        return model;
    }

    /** Sends the prompts and returns the model's text answer (expected to be a JSON document). */
    public String generateJson(String systemPrompt, String userPrompt) {
        if (!isConfigured()) {
            throw new GeminiException("GEMINI_API_KEY is not set");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userPrompt)))));
        body.put("generationConfig", Map.of(
                "responseMimeType", "application/json",
                "maxOutputTokens", 1024));

        String json;
        try {
            json = mapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new GeminiException("Could not build the Gemini request");
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/models/" + model + ":generateContent"))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        // One retry for the "try again in a moment" answers (rate limit / overloaded).
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response = send(request);
            int status = response.statusCode();
            if (status / 100 == 2) {
                return extractText(response.body());
            }
            boolean retryable = status == 429 || status == 500 || status == 503;
            if (retryable && attempt == 1) {
                log.info("Gemini answered {} - retrying once", status);
                sleep(2000);
                continue;
            }
            throw new GeminiException("Gemini answered HTTP " + status + ": " + shorten(response.body()));
        }
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new GeminiException("Gemini unreachable: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GeminiException("Gemini request interrupted");
        }
    }

    @SuppressWarnings("unchecked")
    private String extractText(String responseBody) {
        Map<String, Object> root;
        try {
            root = mapper.readValue(responseBody, Map.class);
        } catch (Exception e) {
            throw new GeminiException("Unreadable response from Gemini");
        }
        if (!(root.get("candidates") instanceof List<?> candidates) || candidates.isEmpty()) {
            // Usually a safety block: promptFeedback explains why.
            throw new GeminiException("Gemini returned no answer: " + shorten(responseBody));
        }
        if (!(candidates.get(0) instanceof Map<?, ?> first)
                || !(first.get("content") instanceof Map<?, ?> content)
                || !(content.get("parts") instanceof List<?> parts)) {
            throw new GeminiException("Gemini returned an empty answer");
        }
        StringBuilder text = new StringBuilder();
        for (Object part : parts) {
            if (part instanceof Map<?, ?> p && p.get("text") instanceof String s
                    && !Boolean.TRUE.equals(p.get("thought"))) {
                text.append(s);
            }
        }
        if (text.isEmpty()) {
            throw new GeminiException("Gemini returned an empty answer");
        }
        return text.toString();
    }

    private static String shorten(String value) {
        if (value == null) return "";
        String flat = value.replaceAll("\\s+", " ").trim();
        return flat.length() > 300 ? flat.substring(0, 300) + "..." : flat;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
