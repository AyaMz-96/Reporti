package com.example.Reporti.ai;

import com.example.Reporti.model.AssignmentRequest;
import com.example.Reporti.model.Category;
import com.example.Reporti.model.DuplicateStatus;
import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.AssignmentRequestRepository;
import com.example.Reporti.repository.CategoryRepository;
import com.example.Reporti.repository.MediaRepository;
import com.example.Reporti.repository.NotificationRepository;
import com.example.Reporti.repository.ReportRepository;
import com.example.Reporti.service.NotificationService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskExecutor;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the manual "Check for duplicates now" flow end to end with in-memory repositories
 * and a fake Gemini server (no database, no real API calls).
 */
class DuplicateScanTest {

    private static final int SECTOR = 2;
    private static final Pattern FIRST_CANDIDATE = Pattern.compile("\\[id (\\d+)\\]");

    private final Map<Long, Report> reports = new LinkedHashMap<>();
    private final List<Long> reportsWithPendingRequest = new ArrayList<>();

    @Test
    void scanMergesDuplicatesOldestFirstAndSkipsReportsThatCannotBeMerged() throws Exception {
        OffsetDateTime now = OffsetDateTime.now();
        add(1, SECTOR, ReportStatus.RECEIVED, null, now.minusHours(5));     // the original
        add(2, SECTOR, ReportStatus.RECEIVED, null, now.minusHours(4));     // duplicate of 1
        add(3, SECTOR, ReportStatus.RECEIVED, null, now.minusHours(3));     // duplicate of 1 (2 is archived by then)
        add(4, SECTOR, ReportStatus.RECEIVED, UUID.randomUUID(), now.minusHours(2)); // already assigned: untouched
        add(5, 3, ReportStatus.RECEIVED, null, now.minusHours(2));          // other sector: untouched
        add(6, SECTOR, ReportStatus.RECEIVED, null, now.minusHours(1));     // pending request: untouched
        reportsWithPendingRequest.add(6L);

        AtomicInteger geminiCalls = new AtomicInteger();
        HttpServer gemini = fakeGemini(geminiCalls);
        try {
            DuplicateDetectionService service = service("key", gemini, 60);

            DuplicateDetectionService.ScanStatus started = service.startScan(SECTOR);

            assertEquals(3, started.total());                 // reports 1, 2 and 3 only
            DuplicateDetectionService.ScanStatus done = service.scanStatus(SECTOR);
            assertFalse(done.running());
            assertEquals(3, done.processed());
            assertEquals(2, done.geminiCalls());              // report 1 has no older candidate: no call
            assertEquals(2, done.merged());
            assertEquals(0, done.failed());
            assertEquals(2, geminiCalls.get());

            assertNull(reports.get(1L).getDuplicateStatus());
            assertEquals(DuplicateStatus.MERGED, reports.get(2L).getDuplicateStatus());
            assertEquals(1L, reports.get(2L).getDuplicateOfReportId());
            assertEquals(DuplicateStatus.MERGED, reports.get(3L).getDuplicateStatus());
            assertEquals(1L, reports.get(3L).getDuplicateOfReportId());   // never into the archived report 2
            assertTrue(reports.get(2L).isArchived());
            assertNull(reports.get(4L).getDuplicateStatus());
            assertNull(reports.get(5L).getDuplicateStatus());
            assertNull(reports.get(6L).getDuplicateStatus());
        } finally {
            gemini.stop(0);
        }
    }

    @Test
    void secondPressDuringTheCooldownIsRefused() throws Exception {
        OffsetDateTime now = OffsetDateTime.now();
        add(1, SECTOR, ReportStatus.RECEIVED, null, now.minusHours(2));
        add(2, SECTOR, ReportStatus.RECEIVED, null, now.minusHours(1));
        HttpServer gemini = fakeGemini(new AtomicInteger());
        try {
            DuplicateDetectionService service = service("key", gemini, 60);
            service.startScan(SECTOR);

            ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.startScan(SECTOR));
            assertEquals(429, e.getStatusCode().value());
        } finally {
            gemini.stop(0);
        }
    }

    @Test
    void withoutAnApiKeyNothingIsStarted() throws Exception {
        add(1, SECTOR, ReportStatus.RECEIVED, null, OffsetDateTime.now());
        HttpServer gemini = fakeGemini(new AtomicInteger());
        try {
            DuplicateDetectionService service = service("", gemini, 0);
            ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.startScan(SECTOR));
            assertEquals(503, e.getStatusCode().value());
        } finally {
            gemini.stop(0);
        }
    }

    @Test
    void aSectorWithNothingToCheckFinishesImmediately() throws Exception {
        HttpServer gemini = fakeGemini(new AtomicInteger());
        try {
            DuplicateDetectionService.ScanStatus status = service("key", gemini, 0).startScan(SECTOR);
            assertFalse(status.running());
            assertEquals(0, status.total());
        } finally {
            gemini.stop(0);
        }
    }

    // ------------------------------------------------------------------ fixtures

    private void add(long id, long sector, ReportStatus status, UUID agent, OffsetDateTime createdAt) throws Exception {
        Report r = new Report();
        set(r, "id", id);
        set(r, "createdAt", createdAt);
        r.setTitle("Power cut " + id);
        r.setDescription("No electricity in the whole street");
        r.setCategoryId(5L);
        r.setSectorId(sector);
        r.setCitizenId(1L);
        r.setLatitude(36.8);
        r.setLongitude(10.18);
        r.setStatus(status);
        r.setAgentId(agent);
        reports.put(id, r);
    }

    private DuplicateDetectionService service(String key, HttpServer gemini, long cooldownSeconds) {
        GeminiClient client = new GeminiClient(key, "m", "http://127.0.0.1:" + gemini.getAddress().getPort(), 10);
        ReportRepository reportRepository = proxy(ReportRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> Optional.ofNullable(reports.get((Long) a[0]));
            case "save" -> {
                Report r = (Report) a[0];
                reports.put(r.getId(), r);
                yield r;
            }
            case "findByArchivedFalseOrderByCreatedAtDesc" -> reports.values().stream()
                    .filter(r -> !r.isArchived())
                    .sorted(Comparator.comparing(Report::getCreatedAt).reversed()).toList();
            case "findDuplicateCandidates" -> reports.values().stream()
                    .filter(r -> !r.isArchived() && r.getId() < (Long) a[0] && r.getDuplicateOfReportId() == null
                            && r.getCategoryId().equals(a[1]) && r.getSectorId().equals(a[2])).toList();
            default -> throw new UnsupportedOperationException(m.getName());
        });
        AssignmentRequestRepository requests = proxy(AssignmentRequestRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByReportIdInAndStatus" -> reportsWithPendingRequest.stream().map(DuplicateScanTest::requestFor).toList();
            case "findByReportIdAndStatus" -> reportsWithPendingRequest.contains((Long) a[0])
                    ? List.of(requestFor((Long) a[0])) : List.of();
            case "save" -> a[0];
            default -> throw new UnsupportedOperationException(m.getName());
        });
        CategoryRepository categories = proxy(CategoryRepository.class,
                (p, m, a) -> Optional.of(new Category()));
        MediaRepository media = proxy(MediaRepository.class, (p, m, a) -> List.of());
        NotificationRepository notifications = proxy(NotificationRepository.class, (p, m, a) -> a == null ? null : a[0]);
        DuplicateResolutionService resolution = new DuplicateResolutionService(
                reportRepository, media, new NotificationService(notifications), requests);
        TaskExecutor sameThread = Runnable::run;   // run the "background" scan right away so the test can assert
        return new DuplicateDetectionService(reportRepository, categories, requests, client,
                new DuplicateJudge(client), resolution, sameThread,
                true, 500, 72, "MERGE", 0.85, 0.60, 30, cooldownSeconds);
    }

    /** Fake Gemini: always answers "same incident" with the first existing report listed in the prompt. */
    private static HttpServer fakeGemini(AtomicInteger calls) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Matcher m = FIRST_CANDIDATE.matcher(body);
            String id = m.find() ? m.group(1) : "null";
            String verdict = "{\\\"matchId\\\":" + id + ",\\\"sameIncident\\\":true,\\\"confidence\\\":0.95,\\\"reason\\\":\\\"same outage\\\"}";
            byte[] response = ("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + verdict + "\"}]}}]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        return server;
    }

    private static AssignmentRequest requestFor(Long reportId) {
        try {
            AssignmentRequest r = new AssignmentRequest();
            set(r, "reportId", reportId);
            return r;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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
