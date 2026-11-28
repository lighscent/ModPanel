package com.xl1te.modpanel.web.api;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.utils.BestLogger;
import com.xl1te.modpanel.utils.GsonProvider;
import com.xl1te.modpanel.web.auth.SessionManager.Session;
import io.javalin.http.Context;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Dependencies and helpers shared by the API handlers: JSON parsing, validation,
 * Bukkit main-thread bridge and JSON responses.
 */
public class ApiSupport {

    public static final String FIELD_USERNAME = "username";
    public static final String FIELD_PASSWORD = "password";
    public static final String SESSION_ATTRIBUTE = "session";

    // Limits match the schema (users.username VARCHAR(50), role VARCHAR(20),
    // user_permissions.permission VARCHAR(100)) plus a password guard.
    public static final Pattern USERNAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]{3,50}");
    public static final Pattern ROLE_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,20}");
    public static final Pattern PERMISSION_PATTERN = Pattern.compile("[A-Za-z0-9._*-]{1,100}");
    public static final int MAX_PASSWORD_LEN = 128;
    public static final int MAX_LOGIN_NAME_LEN = 50;

    /** Max wait for the Bukkit main thread. */
    private static final long SYNC_TIMEOUT_SECONDS = 5;

    private static final Type BODY_TYPE = new TypeToken<Map<String, Object>>() {
    }.getType();

    private final Main plugin;
    private final BestLogger logger;

    public ApiSupport(Main plugin, BestLogger logger) {
        this.plugin = plugin;
        this.logger = logger;
    }

    public Main plugin() {
        return plugin;
    }

    public BestLogger logger() {
        return logger;
    }

    public Gson gson() {
        return GsonProvider.get();
    }

    /**
     * Request JSON body. A missing or invalid body becomes an empty map so handlers
     * answer 400 instead of 500.
     */
    public Map<String, Object> jsonBody(Context ctx) {
        try {
            Map<String, Object> body = ctx.bodyAsClass(BODY_TYPE);
            return body != null ? body : Map.of();
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** String value of a JSON field, or null when absent/null. */
    public static String str(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : value.toString();
    }

    public static UUID tryParseUuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** JSON integer: Gson parses {@code 7} as a Double, and legacy clients send strings. */
    public static Integer asInt(Object value) {
        if (value instanceof Number number) {
            double asDouble = number.doubleValue();
            return asDouble == Math.rint(asDouble) ? number.intValue() : null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Runs the collection on the Bukkit main thread and waits for the result.
     * Bukkit's API is not thread-safe: Javalin handlers run on Jetty threads and must
     * never touch players, worlds or inventories.
     */
    public <T> T callSync(Callable<T> task) throws Exception {
        Future<T> future = plugin.getServer().getScheduler().callSyncMethod(plugin, task);
        try {
            return future.get(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    public double getTPS() {
        try {
            Object provider = plugin.getServer().getClass().getMethod("getTPS").invoke(plugin.getServer());
            if (provider instanceof double[] arr)
                return arr[0];
            if (provider instanceof List<?> list && !list.isEmpty()) {
                Object val = list.get(0);
                if (val instanceof Double)
                    return (Double) val;
            }
            return 20.0;
        } catch (Exception e) {
            return 20.0;
        }
    }

    /** Checks the session snapshot (role, permissions): zero DB queries. */
    public static boolean hasPermission(Session session, String permission) {
        if (!session.enabled()) {
            return false;
        }
        if (session.role().equals("admin") || session.role().equals("owner")) {
            return true;
        }
        return session.permissions().contains(permission);
    }

    public static void error(Context ctx, int status, String message) {
        ctx.status(status).result(GsonProvider.get().toJson(
                Map.of("error", message == null ? "Error" : message)));
    }

    public static void ok(Context ctx) {
        ctx.result("{\"ok\":true}");
    }
}
