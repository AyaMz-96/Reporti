package com.example.Reporti.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AdminUserService {

    public record Caller(String id, String role) {}
    public record AuthenticatedUser(String id, String fullName) {}

    public record AgentInfo(
            String id,
            String email,
            String fullName,
            List<Integer> categoryIds,
            Integer sectorId,
            boolean available,
            String role
    ) {}

    /** The sector a sector manager covers: everything the AI features do for them is limited to it. */
    public record ManagerInfo(String id, Integer sectorId) {
        public boolean canAccessSector(Long reportSectorId) {
            return sectorId != null && reportSectorId != null && sectorId.longValue() == reportSectorId;
        }
    }

    private static final Set<String> ROLES = Set.of("citizen", "agent", "sector_manager", "admin");
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);

    private final String baseUrl;
    private final String serviceKey;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final JsonMapper mapper = JsonMapper.builder().build();

    public AdminUserService(
            @Value("${supabase.url}") String baseUrl,
            @Value("${supabase.service-key}") String serviceKey) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.serviceKey = serviceKey;
    }

    public Caller requireAdmin(String authHeader) {
        Map<String, Object> user = authenticatedUser(authHeader);
        String role = roleOf(user);
        if (!"admin".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin only");
        }
        return new Caller(String.valueOf(user.get("id")), role);
    }

    public AuthenticatedUser resolveUserFromToken(String authHeader) {
        Map<String, Object> user = authenticatedUser(authHeader);
        String fullName = null;
        Object metadata = user.get("user_metadata");
        if (metadata instanceof Map<?, ?> meta && meta.get("full_name") instanceof String name
                && !name.isBlank()) {
            fullName = name.trim();
        }
        return new AuthenticatedUser(String.valueOf(user.get("id")), fullName);
    }

    /**
     * Assigning agents to reports is a sector manager feature (admins cannot do it).
     * The returned info carries the manager's sector, which scopes what they may assign.
     */
    public AgentInfo requireSectorManager(String authHeader) {
        Map<String, Object> user = authenticatedUser(authHeader);
        String role = roleOf(user);
        if (!"sector_manager".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only sector managers can assign agents to reports");
        }
        AgentInfo info = toAgentInfo(user, role);
        if (info.sectorId() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Your profile has no sector configured, so you cannot assign reports");
        }
        return info;
    }

    public AgentInfo resolveAgentFromToken(String authHeader) {
        Map<String, Object> user = authenticatedUser(authHeader);
        String role = roleOf(user);
        if (!"agent".equals(role) && !"sector_manager".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only agents can use personal-assignment endpoints (role was " + role + ")");
        }
        return toAgentInfo(user, role);
    }

    @SuppressWarnings("unchecked")
    private AgentInfo toAgentInfo(Map<String, Object> user, String role) {
        Map<String, Object> meta = (Map<String, Object>) user.get("user_metadata");
        String id = String.valueOf(user.get("id"));
        String email = (String) user.get("email");
        String fullName = meta != null && meta.get("full_name") instanceof String s ? s : email;
        List<Integer> categoryIds = extractCategoryIds(meta);
        Integer sectorId = meta != null ? toIntOrNull(meta.get("sectorId")) : null;
        boolean available = meta == null || !Boolean.FALSE.equals(meta.get("is_available"));
        return new AgentInfo(id, email, fullName, categoryIds, sectorId, available, role);
    }

    private Map<String, Object> authenticatedUser(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing token");
        }
        try {
            return parse(send("GET", "/auth/v1/user", null, authHeader));
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token");
            }
            throw e;
        }
    }

    public String list() {
        return send("GET", "/auth/v1/admin/users?per_page=200", null, adminBearer());
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getAvailableAgents(Integer categoryId, Integer sectorId) {
        return findAgents(categoryId, sectorId, true);
    }

    /** The agent with this id when their profile sector is the given one (availability ignored). */
    public Optional<Map<String, Object>> findAgentInSector(String agentId, Integer sectorId) {
        return findAgents(null, sectorId, false).stream()
                .filter(u -> agentId.equalsIgnoreCase(String.valueOf(u.get("id"))))
                .findFirst();
    }

    /** The available agents of one sector, with their category and sector profile (for the AI recommendation). */
    public List<AgentInfo> listAvailableAgentInfos(Integer sectorId) {
        List<AgentInfo> agents = new ArrayList<>();
        for (Map<String, Object> user : getAvailableAgents(null, sectorId)) {
            agents.add(toAgentInfo(user, "agent"));
        }
        return agents;
    }

    /** Full name from the user's metadata, else their email. */
    public String displayNameOf(Map<String, Object> user) {
        if (user.get("user_metadata") instanceof Map<?, ?> meta
                && meta.get("full_name") instanceof String name && !name.isBlank()) {
            return name.trim();
        }
        return String.valueOf(user.get("email"));
    }

    /**
     * The agent / sector manager behind this token, or null for anyone else (citizens, admins,
     * missing or invalid token). Lets shared endpoints serve staff and citizens differently.
     */
    public AgentInfo staffOrNull(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) return null;
        try {
            Map<String, Object> user = authenticatedUser(authHeader);
            String role = roleOf(user);
            if (!"agent".equals(role) && !"sector_manager".equals(role)) return null;
            return toAgentInfo(user, role);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) return null;
            throw e;
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> findAgents(Integer categoryId, Integer sectorId, boolean onlyAvailable) {
        String json = list();
        try {
            Map<String, Object> response = mapper.readValue(json, Map.class);
            List<Map<String, Object>> users = (List<Map<String, Object>>) response.get("users");
            if (users == null) return List.of();

            return users.stream()
                .filter(u -> {
                    Map<String, Object> appMeta = (Map<String, Object>) u.get("app_metadata");
                    Map<String, Object> userMeta = (Map<String, Object>) u.get("user_metadata");
                    if (appMeta == null || !"agent".equals(appMeta.get("role"))) return false;
                    if (userMeta == null) return false;
                    if (onlyAvailable && Boolean.FALSE.equals(userMeta.get("is_available"))) return false;

                    if (categoryId != null) {
                        List<Integer> agentCats = extractCategoryIds(userMeta);
                        if (!agentCats.contains(categoryId)) return false;
                    }
                    if (sectorId != null) {
                        Integer aSec = toIntOrNull(userMeta.get("sectorId"));
                        if (aSec == null || !aSec.equals(sectorId)) return false;
                    }
                    return true;
                })
                .collect(Collectors.toList());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to parse agents");
        }
    }

    public String create(String email, String password, String fullName, String phone, String role,
                         List<Integer> categoryIds, Integer sectorId) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("full_name", fullName);
        meta.put("phone", phone);
        if (categoryIds != null && !categoryIds.isEmpty()) meta.put("categoryIds", categoryIds);
        if (sectorId != null) meta.put("sectorId", sectorId);
        if ("agent".equals(role)) meta.put("is_available", true);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", password);
        body.put("email_confirm", true);
        body.put("user_metadata", meta);
        body.put("app_metadata", Map.of("role", checkRole(role == null ? "citizen" : role)));
        return send("POST", "/auth/v1/admin/users", toJson(body), adminBearer());
    }

    public String update(String id, String fullName, String phone, String role, Boolean suspended,
                         List<Integer> categoryIds, Integer sectorId) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (fullName != null || phone != null || categoryIds != null || sectorId != null) {
            Map<String, Object> meta = new LinkedHashMap<>();
            if (fullName != null) meta.put("full_name", fullName);
            if (phone != null) meta.put("phone", phone);
            if (categoryIds != null) meta.put("categoryIds", categoryIds);
            if (sectorId != null) meta.put("sectorId", sectorId);
            body.put("user_metadata", meta);
        }
        if (role != null) body.put("app_metadata", Map.of("role", checkRole(role)));
        if (suspended != null) body.put("ban_duration", suspended ? "876000h" : "none");
        return send("PUT", "/auth/v1/admin/users/" + checkId(id), toJson(body), adminBearer());
    }

    public void delete(String id) {
        send("DELETE", "/auth/v1/admin/users/" + checkId(id), null, adminBearer());
    }

    @SuppressWarnings("unchecked")
    private String roleOf(Map<String, Object> user) {
        Object meta = user.get("app_metadata");
        if (meta instanceof Map<?, ?> m && m.get("role") instanceof String r) return r;
        return "citizen";
    }

    @SuppressWarnings("unchecked")
    private List<Integer> extractCategoryIds(Map<String, Object> meta) {
        if (meta == null) return List.of();
        Object raw = meta.get("categoryIds");
        if (raw instanceof List<?> list) {
            List<Integer> out = new ArrayList<>();
            for (Object o : list) {
                Integer i = toIntOrNull(o);
                if (i != null) out.add(i);
            }
            return out;
        }
        Integer single = toIntOrNull(meta.get("categoryId"));
        return single != null ? List.of(single) : List.of();
    }

    private Integer toIntOrNull(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(o.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String adminBearer() {
        return serviceKey.startsWith("sb_secret_") ? null : "Bearer " + serviceKey;
    }

    private String checkRole(String role) {
        if (!ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid role");
        }
        return role;
    }

    private String checkId(String id) {
        try {
            return UUID.fromString(id).toString();
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user id");
        }
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "JSON error");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String json) {
        try {
            return mapper.readValue(json, Map.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unexpected response from Supabase");
        }
    }

    private String send(String method, String path, String json, String bearer) {
        HttpRequest.BodyPublisher body = json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json);

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(REQUEST_TIMEOUT)
                .header("apikey", serviceKey)
                .header("Content-Type", "application/json")
                .method(method, body);
        if (bearer != null) builder.header("Authorization", bearer);
        HttpRequest request = builder.build();

        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                HttpStatus status = HttpStatus.resolve(response.statusCode());
                throw new ResponseStatusException(
                        status != null ? status : HttpStatus.BAD_GATEWAY, response.body());
            }
            return response.body();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Supabase unreachable: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Request interrupted");
        }
    }
}