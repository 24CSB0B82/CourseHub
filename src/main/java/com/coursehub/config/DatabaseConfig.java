package com.coursehub.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Provides JDBC connections configured from environment variables or a local .env file.
 * Keeps credentials strictly out of source code.
 */
public class DatabaseConfig {

    private final String jdbcUrl;
    private final String username;
    private final String password;

    public DatabaseConfig() {
        Map<String, String> dotEnv = loadDotEnv(Path.of(".env"));
        String host = resolve("POSTGRES_HOST", dotEnv, "localhost");
        String port = resolve("POSTGRES_PORT", dotEnv, "5432");
        String db = resolve("POSTGRES_DB", dotEnv, "coursehub");

        this.jdbcUrl = resolve("COURSEHUB_JDBC_URL", dotEnv,
                "jdbc:postgresql://" + host + ":" + port + "/" + db);
        this.username = resolve("POSTGRES_USER", dotEnv, "coursehub_admin");
        this.password = resolve("POSTGRES_PASSWORD", dotEnv, null);

        if (this.password == null || this.password.isBlank()) {
            throw new IllegalStateException(
                    "POSTGRES_PASSWORD is not set. Copy .env.example to .env and configure it.");
        }
    }

    public DatabaseConfig(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    private static String resolve(String key, Map<String, String> dotEnv, String fallback) {
        String envVal = System.getenv(key);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String fileVal = dotEnv.get(key);
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal.trim();
        }
        return fallback;
    }

    private static Map<String, String> loadDotEnv(Path path) {
        Map<String, String> values = new HashMap<>();
        if (!Files.exists(path)) {
            return values;
        }
        try {
            List<String> lines = Files.readAllLines(path);
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq > 0) {
                    String key = line.substring(0, eq).trim();
                    String val = line.substring(eq + 1).trim();
                    // Strip optional matching quotes
                    if (val.length() >= 2
                            && ((val.startsWith("\"") && val.endsWith("\""))
                            || (val.startsWith("'") && val.endsWith("'")))) {
                        val = val.substring(1, val.length() - 1);
                    }
                    values.put(key, val);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read .env file: " + path, e);
        }
        return values;
    }
}
