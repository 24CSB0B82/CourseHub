package com.coursehub;

import com.coursehub.config.DatabaseConfig;
import com.coursehub.exception.EntityNotFoundException;
import com.coursehub.exception.RegistrationException;
import com.coursehub.model.DropResult;
import com.coursehub.model.EnrollmentResult;
import com.coursehub.service.RegistrationService;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Lightweight HTTP/REST API built on JDK's com.sun.net.httpserver.HttpServer.
 * Exposes CourseHub's transactional Java/JDBC RegistrationService to the React frontend.
 */
public class ApiServer {

    private static final int DEFAULT_PORT = 8080;
    private static final String DEFAULT_YEAR = "2026-2027";
    private static final String DEFAULT_TERM = "ODD";
    private static final OffsetDateTime DEMO_WINDOW_DATE = OffsetDateTime.parse("2026-08-03T10:00:00+05:30");

    private final DatabaseConfig dbConfig;
    private final RegistrationService service;
    private final Gson gson;

    public ApiServer(DatabaseConfig dbConfig) {
        this.dbConfig = dbConfig;
        this.service = new RegistrationService(dbConfig);
        this.gson = new GsonBuilder()
                .registerTypeAdapter(LocalTime.class, new TypeAdapter<LocalTime>() {
                    @Override
                    public void write(JsonWriter out, LocalTime value) throws IOException {
                        if (value == null) out.nullValue();
                        else out.value(value.toString());
                    }
                    @Override
                    public LocalTime read(JsonReader in) throws IOException {
                        return LocalTime.parse(in.nextString());
                    }
                })
                .registerTypeAdapter(OffsetDateTime.class, new TypeAdapter<OffsetDateTime>() {
                    @Override
                    public void write(JsonWriter out, OffsetDateTime value) throws IOException {
                        if (value == null) out.nullValue();
                        else out.value(value.toString());
                    }
                    @Override
                    public OffsetDateTime read(JsonReader in) throws IOException {
                        return OffsetDateTime.parse(in.nextString());
                    }
                })
                .create();
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", String.valueOf(DEFAULT_PORT)));
        DatabaseConfig config = new DatabaseConfig();
        ApiServer api = new ApiServer(config);
        api.start(port);
    }

    public HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newFixedThreadPool(12));

        server.createContext("/api/health", ex -> handle(ex, () -> {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendError(ex, 405, "Method not allowed");
                return;
            }
            try (Connection conn = dbConfig.getConnection()) {
                boolean ok = conn.isValid(3);
                sendJson(ex, ok ? 200 : 503, Map.of("status", ok ? "ok" : "db_unavailable", "demoDate", DEMO_WINDOW_DATE.toString()));
            }
        }));

        server.createContext("/api/students", ex -> handle(ex, () -> {
            requireMethod(ex, "GET");
            sendJson(ex, 200, service.listStudents());
        }));

        server.createContext("/api/sections", ex -> handle(ex, () -> {
            requireMethod(ex, "GET");
            Map<String, String> q = parseQuery(ex);
            String year = q.getOrDefault("academicYear", DEFAULT_YEAR);
            String term = q.getOrDefault("term", DEFAULT_TERM);
            Long studentId = q.containsKey("studentId") && !q.get("studentId").isBlank()
                    ? Long.parseLong(q.get("studentId")) : null;
            sendJson(ex, 200, service.listSectionViews(year, term, studentId));
        }));

        server.createContext("/api/timetable", ex -> handle(ex, () -> {
            requireMethod(ex, "GET");
            Map<String, String> q = parseQuery(ex);
            String roll = q.getOrDefault("rollNumber", "");
            String year = q.getOrDefault("academicYear", DEFAULT_YEAR);
            String term = q.getOrDefault("term", DEFAULT_TERM);
            if (roll.isBlank()) {
                sendError(ex, 400, "rollNumber is required");
                return;
            }
            sendJson(ex, 200, service.getStudentTimetable(roll, year, term));
        }));

        server.createContext("/api/transcript", ex -> handle(ex, () -> {
            requireMethod(ex, "GET");
            String roll = parseQuery(ex).getOrDefault("rollNumber", "");
            if (roll.isBlank()) {
                sendError(ex, 400, "rollNumber is required");
                return;
            }
            sendJson(ex, 200, service.getTranscript(roll));
        }));

        server.createContext("/api/waitlist", ex -> handle(ex, () -> {
            if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
                String sectionParam = parseQuery(ex).get("sectionId");
                if (sectionParam == null || sectionParam.isBlank()) {
                    sendError(ex, 400, "sectionId is required");
                    return;
                }
                sendJson(ex, 200, service.getWaitlist(Long.parseLong(sectionParam)));
            } else if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
                JsonObject body = readJsonBody(ex);
                long studentId = body.get("studentId").getAsLong();
                long sectionId = body.get("sectionId").getAsLong();
                OffsetDateTime asOf = parseAsOf(body);
                long waitlistId = service.joinWaitlist(studentId, sectionId, asOf);
                sendJson(ex, 201, Map.of(
                        "waitlistId", waitlistId,
                        "status", "WAITING",
                        "message", "Added to FIFO waitlist (id=" + waitlistId + ")"
                ));
            } else {
                sendError(ex, 405, "Method not allowed");
            }
        }));

        server.createContext("/api/analytics", ex -> handle(ex, () -> {
            requireMethod(ex, "GET");
            Map<String, String> q = parseQuery(ex);
            String year = q.getOrDefault("academicYear", DEFAULT_YEAR);
            String term = q.getOrDefault("term", DEFAULT_TERM);
            sendJson(ex, 200, service.getAnalytics(year, term));
        }));

        server.createContext("/api/enroll", ex -> handle(ex, () -> {
            requireMethod(ex, "POST");
            JsonObject body = readJsonBody(ex);
            long studentId = body.get("studentId").getAsLong();
            long sectionId = body.get("sectionId").getAsLong();
            EnrollmentResult result = service.enrollStudent(studentId, sectionId, parseAsOf(body));
            sendJson(ex, 201, result);
        }));

        server.createContext("/api/drop", ex -> handle(ex, () -> {
            requireMethod(ex, "POST");
            JsonObject body = readJsonBody(ex);
            long studentId = body.get("studentId").getAsLong();
            long sectionId = body.get("sectionId").getAsLong();
            DropResult result = service.dropAndPromote(studentId, sectionId, parseAsOf(body));
            sendJson(ex, 200, result);
        }));

        server.start();
        System.out.println("CourseHub API server running on http://127.0.0.1:" + port);
        return server;
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void run() throws Exception;
    }

    private void handle(HttpExchange ex, ExchangeHandler action) throws IOException {
        addCorsHeaders(ex);
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(204, -1);
            ex.close();
            return;
        }
        try {
            action.run();
        } catch (RegistrationException e) {
            sendError(ex, 409, e.getMessage());
        } catch (EntityNotFoundException e) {
            sendError(ex, 404, e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            sendError(ex, 400, e.getMessage());
        } catch (Exception e) {
            sendError(ex, 500, "Internal error: " + e.getMessage());
        }
    }

    private static void requireMethod(HttpExchange ex, String method) {
        if (!method.equalsIgnoreCase(ex.getRequestMethod())) {
            throw new IllegalArgumentException("Expected HTTP " + method);
        }
    }

    private static OffsetDateTime parseAsOf(JsonObject body) {
        if (body.has("asOf") && !body.get("asOf").isJsonNull()) {
            String raw = body.get("asOf").getAsString().trim();
            if (!raw.isEmpty()) {
                return OffsetDateTime.parse(raw);
            }
        }
        return DEMO_WINDOW_DATE;
    }

    private JsonObject readJsonBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (raw.isBlank()) {
                throw new IllegalArgumentException("Request body cannot be empty");
            }
            return JsonParser.parseString(raw).getAsJsonObject();
        }
    }

    private static Map<String, String> parseQuery(HttpExchange ex) {
        Map<String, String> result = new HashMap<>();
        String query = ex.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) {
            return result;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                result.put(k, v);
            }
        }
        return result;
    }

    private void addCorsHeaders(HttpExchange ex) {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "Unknown error" : message));
    }

    private void sendJson(HttpExchange ex, int status, Object payload) throws IOException {
        byte[] bytes = gson.toJson(payload).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
