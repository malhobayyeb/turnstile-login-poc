package com.example.turnstile;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

@SpringBootApplication
@RestController
@CrossOrigin
public class App {
    private static final String TURNSTILE_SECRET_KEY =
            System.getenv().getOrDefault("TURNSTILE_SECRET_KEY", "YOUR_TURNSTILE_SECRET_KEY");
    private static final String EXPECTED_HOSTNAME =
            System.getenv().getOrDefault("TURNSTILE_EXPECTED_HOSTNAME", "localhost");
    private static final String VALID_USERNAME = "Mohammad";
    private static final String VALID_PASSWORD = "abcd1234";

    private final RestTemplate http;
    private final ObjectMapper json = new ObjectMapper();

    public App() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.http = new RestTemplate(factory);
    }

    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, Object> body) {
        String token = str(body, "turnstileToken");
        String username = str(body, "username");
        String password = str(body, "password");

        if (isBlank(token)) {
            return fail(400, "missing-token", "Turnstile token is required. Complete the CAPTCHA before logging in.", null);
        }
        if (token.length() > 2048) {
            return fail(400, "invalid-token-length", "Turnstile token exceeds the maximum allowed length of 2048 characters.", null);
        }
        if (isBlank(username) || isBlank(password)) {
            return fail(400, "missing-credentials", "Username and password are required.", null);
        }
        if (isBlank(TURNSTILE_SECRET_KEY) || "YOUR_TURNSTILE_SECRET_KEY".equals(TURNSTILE_SECRET_KEY)) {
            return fail(500, "missing-secret", "Server Turnstile secret key is not configured.", null);
        }

        Map<String, String> payload = new HashMap<String, String>();
        payload.put("secret", TURNSTILE_SECRET_KEY);
        payload.put("response", token.trim());

        Map<?, ?> res;
        try {
            res = http.postForObject(
                    "https://challenges.cloudflare.com/turnstile/v0/siteverify",
                    payload,
                    Map.class);
        } catch (HttpStatusCodeException ex) {
            res = parseJson(ex.getResponseBodyAsString());
            if (res == null) {
                return fail(502, "turnstile-unavailable", "Cloudflare Turnstile returned HTTP " + ex.getRawStatusCode() + ".", null);
            }
        } catch (Exception ex) {
            if (isTimeout(ex)) {
                return fail(504, "turnstile-timeout", "Cloudflare Turnstile verification timed out. Please try again.", null);
            }
            return fail(502, "turnstile-unavailable", "Unable to reach Cloudflare Turnstile verification service. Please try again.", null);
        }

        System.out.println("siteverify=" + res);
        if (res == null) {
            return fail(502, "turnstile-empty-response", "Cloudflare Turnstile returned an empty verification response.", null);
        }

        if (!Boolean.TRUE.equals(res.get("success"))) {
            return mapCloudflareError(res);
        }

        Object hostname = res.get("hostname");
        if (!EXPECTED_HOSTNAME.equals(hostname)) {
            return fail(
                    403,
                    "hostname-mismatch",
                    "Turnstile token hostname mismatch (expected " + EXPECTED_HOSTNAME + ", got " + hostname + ").",
                    res);
        }

        if (!VALID_USERNAME.equals(username) || !VALID_PASSWORD.equals(password)) {
            return fail(401, "invalid-credentials", "Invalid username or password.", res);
        }

        Map<String, Object> ok = new LinkedHashMap<String, Object>();
        ok.put("success", true);
        ok.put("code", "login-success");
        ok.put("message", "Login successful.");
        ok.put("username", VALID_USERNAME);
        ok.put("turnstile", res);
        return ResponseEntity.ok(ok);
    }

    private ResponseEntity<Map<String, Object>> mapCloudflareError(Map<?, ?> res) {
        Object rawCodes = res.get("error-codes");
        List<?> codes = rawCodes instanceof List ? (List<?>) rawCodes : Collections.emptyList();
        String first = codes.isEmpty() ? "" : String.valueOf(codes.get(0));
        switch (first) {
            case "timeout-or-duplicate":
                return fail(
                        403,
                        first,
                        "Turnstile token has expired or was already used. Refresh the CAPTCHA and try again.",
                        res);
            case "invalid-input-response":
                return fail(
                        403,
                        first,
                        "Turnstile token is invalid or malformed. Refresh the CAPTCHA and try again.",
                        res);
            case "missing-input-response":
                return fail(
                        400,
                        first,
                        "Turnstile token was missing in the Cloudflare verification request.",
                        res);
            case "bad-request":
                return fail(
                        400,
                        first,
                        "Cloudflare rejected the verification request as malformed.",
                        res);
            case "missing-input-secret":
                return fail(
                        500,
                        first,
                        "Server Turnstile secret key is missing.",
                        res);
            case "invalid-input-secret":
                return fail(
                        500,
                        first,
                        "Server Turnstile secret key was rejected by Cloudflare.",
                        res);
            case "internal-error":
                return fail(
                        502,
                        first,
                        "Cloudflare Turnstile encountered an internal error. Please try again.",
                        res);
            default:
                return fail(
                        403,
                        first.isEmpty() ? "verification-failed" : first,
                        "Turnstile verification failed. Please complete the CAPTCHA again.",
                        res);
        }
    }

    private static ResponseEntity<Map<String, Object>> fail(int status, String code, String message, Map<?, ?> turnstile) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("success", false);
        body.put("code", code);
        body.put("message", message);
        if (turnstile != null) {
            body.put("turnstile", turnstile);
        }
        return ResponseEntity.status(status).body(body);
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        Object value = body.get(key);
        return value instanceof String ? (String) value : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private Map<?, ?> parseJson(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        try {
            return json.readValue(raw, Map.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean isTimeout(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }

    @RestControllerAdvice
    static class ErrorHandler {
        @ExceptionHandler(HttpMessageNotReadableException.class)
        ResponseEntity<Map<String, Object>> badJson() {
            return fail(400, "invalid-json", "Request body must be valid JSON.", null);
        }

        @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
        ResponseEntity<Map<String, Object>> badMediaType() {
            return fail(415, "unsupported-media-type", "Content-Type must be application/json.", null);
        }

        @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
        ResponseEntity<Map<String, Object>> badMethod() {
            return fail(405, "method-not-allowed", "Method not allowed. Use POST /login.", null);
        }

        @ExceptionHandler(Exception.class)
        ResponseEntity<Map<String, Object>> unexpected() {
            return fail(500, "internal-error", "An unexpected server error occurred.", null);
        }
    }
}
