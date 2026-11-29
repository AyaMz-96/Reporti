package com.example.Reporti.ai;

import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportTranslation;
import com.example.Reporti.repository.ReportRepository;
import com.example.Reporti.repository.ReportTranslationRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "See translation": caching, same-language detection, rate limit and bad input, with a fake Gemini server. */
class TranslationServiceTest {

    private static final String TRANSLATED =
            "{\\\"sourceLanguage\\\":\\\"fr\\\",\\\"sameLanguage\\\":false,\\\"title\\\":\\\"Power cut\\\",\\\"description\\\":\\\"No electricity in the whole street\\\"}";
    private static final String SAME =
            "{\\\"sourceLanguage\\\":\\\"en\\\",\\\"sameLanguage\\\":true,\\\"title\\\":\\\"\\\",\\\"description\\\":\\\"\\\"}";

    private final Map<Long, Report> reports = new HashMap<>();
    private final Map<String, ReportTranslation> stored = new HashMap<>();
    private final AtomicInteger geminiCalls = new AtomicInteger();
    private final AtomicReference<String> geminiAnswer = new AtomicReference<>(TRANSLATED);
    private final AtomicReference<String> lastPrompt = new AtomicReference<>();

    @Test
    void translatesOnceThenServesTheCachedTranslation() throws Exception {
        addReport(7, "Coupure de courant", "Plus d'électricité dans toute la rue");
        HttpServer server = fakeGemini();
        try {
            TranslationService service = service("key", server, 20);

            TranslationService.TranslationResult first = service.translate(7L, "en", "1.1.1.1");
            TranslationService.TranslationResult second = service.translate(7L, "EN", "2.2.2.2");

            assertFalse(first.cached());
            assertEquals("Power cut", first.title());
            assertEquals("No electricity in the whole street", first.description());
            assertEquals("fr", first.sourceLang());
            assertFalse(first.sameLanguage());
            assertTrue(second.cached());
            assertEquals("Power cut", second.title());
            assertEquals(1, geminiCalls.get());                      // the second visitor cost nothing
            assertTrue(lastPrompt.get().contains("Coupure de courant"));
            assertTrue(lastPrompt.get().contains("into English"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aReportAlreadyInTheReadersLanguageIsReportedAsSuch() throws Exception {
        addReport(8, "Street light broken", "The light is out");
        geminiAnswer.set(SAME);
        HttpServer server = fakeGemini();
        try {
            TranslationService.TranslationResult result = service("key", server, 20).translate(8L, "en", "ip");

            assertTrue(result.sameLanguage());
            assertNull(result.title());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void editedReportIsTranslatedAgain() throws Exception {
        addReport(9, "Nid de poule", "Grand trou dans la route");
        HttpServer server = fakeGemini();
        try {
            TranslationService service = service("key", server, 20);
            service.translate(9L, "en", "ip");

            reports.get(9L).setDescription("Grand trou dans la route, très dangereux");
            TranslationService.TranslationResult again = service.translate(9L, "en", "ip");

            assertFalse(again.cached());
            assertEquals(2, geminiCalls.get());
            assertEquals(1, stored.size());                           // the row is reused, not duplicated
        } finally {
            server.stop(0);
        }
    }

    @Test
    void uncachedRequestsAreRateLimitedButCachedOnesAreNot() throws Exception {
        addReport(1, "Un", "un");
        addReport(2, "Deux", "deux");
        addReport(3, "Trois", "trois");
        HttpServer server = fakeGemini();
        try {
            TranslationService service = service("key", server, 2);   // 2 new translations per minute

            service.translate(1L, "en", "ip");
            service.translate(2L, "en", "ip");
            ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.translate(3L, "en", "ip"));
            assertEquals(429, e.getStatusCode().value());

            assertTrue(service.translate(1L, "en", "ip").cached());   // still fine: no Gemini call
            assertEquals(2, geminiCalls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void badInputIsRefusedBeforeAnyGeminiCall() throws Exception {
        addReport(4, "Titre", "texte");
        HttpServer server = fakeGemini();
        try {
            TranslationService service = service("key", server, 20);

            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> service.translate(4L, "de", "ip")).getStatusCode().value());
            assertEquals(404, assertThrows(ResponseStatusException.class,
                    () -> service.translate(99L, "en", "ip")).getStatusCode().value());
            assertEquals(503, assertThrows(ResponseStatusException.class,
                    () -> service("", server, 20).translate(4L, "en", "ip")).getStatusCode().value());
            assertEquals(0, geminiCalls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void anUnusableAnswerIsAnErrorAndIsNotCached() throws Exception {
        addReport(5, "Titre", "texte");
        geminiAnswer.set("not json");
        HttpServer server = fakeGemini();
        try {
            TranslationService service = service("key", server, 20);

            assertEquals(502, assertThrows(ResponseStatusException.class,
                    () -> service.translate(5L, "en", "ip")).getStatusCode().value());
            assertTrue(stored.isEmpty());
        } finally {
            server.stop(0);
        }
    }

    // ------------------------------------------------------------------ fixtures

    private void addReport(long id, String title, String description) throws Exception {
        Report r = new Report();
        set(r, "id", id);
        r.setTitle(title);
        r.setDescription(description);
        reports.put(id, r);
    }

    private TranslationService service(String key, HttpServer server, int limitPerMinute) {
        GeminiClient client = new GeminiClient(key, "m", "http://127.0.0.1:" + server.getAddress().getPort(), 10);
        ReportRepository reportRepository = proxy(ReportRepository.class, (p, m, a) -> {
            if (m.getName().equals("findById")) return Optional.ofNullable(reports.get((Long) a[0]));
            throw new UnsupportedOperationException(m.getName());
        });
        ReportTranslationRepository translations = proxy(ReportTranslationRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByReportIdAndTargetLang" -> Optional.ofNullable(stored.get(a[0] + ":" + a[1]));
            case "save" -> {
                ReportTranslation t = (ReportTranslation) a[0];
                stored.put(t.getReportId() + ":" + t.getTargetLang(), t);
                yield t;
            }
            default -> throw new UnsupportedOperationException(m.getName());
        });
        return new TranslationService(reportRepository, translations, client, true, limitPerMinute);
    }

    private HttpServer fakeGemini() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            geminiCalls.incrementAndGet();
            lastPrompt.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String answer = geminiAnswer.get();
            String text = answer.startsWith("{") ? answer : answer;
            byte[] response = ("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}]}}]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        return server;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static void set(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }
}
