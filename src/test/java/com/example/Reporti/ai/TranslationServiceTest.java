package com.example.Reporti.ai;

import com.example.Reporti.model.Report;
import com.example.Reporti.repository.ReportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TranslationServiceTest {

    private final Map<Long, Report> reports = new HashMap<>();

    @Test
    void badInputIsRefusedBeforeTranslation() throws Exception {
        addReport(4, "Titre", "texte");
        TranslationService service = service("");

        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.translate(4L, "de", "ip")).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.translate(99L, "en", "ip")).getStatusCode().value());
    }

    @Test
    void missingApiKeyReturnsServiceUnavailable() throws Exception {
        addReport(5, "Titre", "texte");

        assertEquals(503, assertThrows(ResponseStatusException.class,
                () -> service("").translate(5L, "en", "ip")).getStatusCode().value());
    }

    private void addReport(long id, String title, String description) throws Exception {
        Report report = new Report();
        set(report, "id", id);
        report.setTitle(title);
        report.setDescription(description);
        reports.put(id, report);
    }

    private TranslationService service(String apiKey) {
        ReportRepository repository = proxy(ReportRepository.class, (proxy, method, args) -> {
            if (method.getName().equals("findById")) {
                return Optional.ofNullable(reports.get((Long) args[0]));
            }
            throw new UnsupportedOperationException(method.getName());
        });
        return new TranslationService(repository, apiKey, "claude-haiku-5-5");
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static void set(Object target, String field, Object value) throws Exception {
        Field declaredField = target.getClass().getDeclaredField(field);
        declaredField.setAccessible(true);
        declaredField.set(target, value);
    }
}
