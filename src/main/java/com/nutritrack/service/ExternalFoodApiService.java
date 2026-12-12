package com.nutritrack.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.dto.Responses.OnlineFood;
import com.nutritrack.dto.Responses.OnlineFoodDetail;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.FoodServing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Talks to the USDA FoodData Central API (https://fdc.nal.usda.gov).
 * - The API key is sent in the X-Api-Key header, never in a URL, and is never logged.
 * - Only a few requests may run at the same time (Semaphore).
 * - Every request has a timeout, and temporary failures are retried once.
 */
@Service
public class ExternalFoodApiService {

    private static final Logger log = LoggerFactory.getLogger(ExternalFoodApiService.class);
    public static final String UNAVAILABLE_MESSAGE =
            "Online food search is temporarily unavailable. You can continue searching foods in our local database.";

    // Generic foods with complete per-100 g data. Branded products are not used.
    private static final List<String> DATA_TYPES = List.of("Foundation", "SR Legacy", "Survey (FNDDS)");

    private final String apiKey;
    private final String baseUrl;
    private final Duration timeout;
    private final Semaphore concurrentRequests;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;

    // Remembered for the health check, so it does not need to call the API itself
    private volatile long lastFailureTime = 0;
    private volatile String lastFailureReason = null;

    public ExternalFoodApiService(@Value("${usda.api-key}") String apiKey,
                                  @Value("${usda.base-url}") String baseUrl,
                                  @Value("${usda.timeout-seconds}") int timeoutSeconds,
                                  @Value("${usda.max-concurrent-requests}") int maxConcurrent,
                                  ObjectMapper objectMapper, RateLimitService rateLimitService) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = baseUrl;
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.concurrentRequests = new Semaphore(maxConcurrent);
        this.httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        if (this.apiKey.isEmpty()) {
            log.info("USDA_API_KEY is not set: online food search is switched off, local search works normally.");
        }
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    public Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("configured", isConfigured());
        boolean recentFailure = System.currentTimeMillis() - lastFailureTime < 5 * 60_000;
        status.put("recentFailure", recentFailure);
        if (recentFailure) status.put("lastFailureReason", lastFailureReason);
        return status;
    }

    /** Searches USDA. Only foods with all four nutrient values are returned. */
    public List<OnlineFood> search(String term) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", term);
        body.put("dataType", DATA_TYPES);
        body.put("pageSize", 20);
        JsonNode root = send("/foods/search", body);

        List<OnlineFood> results = new ArrayList<>();
        for (JsonNode node : root.path("foods")) {
            OnlineFood food = parseFood(node);
            if (food != null) results.add(food);
        }
        return results;
    }

    /** Full details of one food, including serving sizes. Returns null if USDA does not have it. */
    public OnlineFoodDetail getFood(long fdcId) {
        JsonNode root = send("/food/" + fdcId, null);
        if (root == null) return null;
        OnlineFood food = parseFood(root);
        if (food == null) return null;
        return new OnlineFoodDetail(food, parsePortions(root));
    }

    // ---------------- HTTP ----------------

    private JsonNode send(String path, Object body) {
        if (!isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Online food search is not set up (no USDA API key). You can still search the local food database.");
        }
        boolean acquired = false;
        try {
            acquired = concurrentRequests.tryAcquire(3, TimeUnit.SECONDS);
            if (!acquired) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Online search is busy. Please try again in a moment.");
            }
            // One retry for temporary problems (timeouts, network errors, USDA server errors)
            for (int attempt = 1; ; attempt++) {
                try {
                    return sendOnce(path, body);
                } catch (TemporaryFailure e) {
                    if (attempt >= 2) {
                        recordFailure(e.getMessage());
                        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
                    }
                    Thread.sleep(1000);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
        } finally {
            if (acquired) concurrentRequests.release();
        }
    }

    private JsonNode sendOnce(String path, Object body) throws InterruptedException {
        HttpResponse<String> response;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(timeout)
                    .header("X-Api-Key", apiKey)
                    .header("Accept", "application/json");
            if (body != null) {
                builder.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
            }
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new TemporaryFailure("network error or timeout");
        }

        int code = response.statusCode();
        if (code == 200) {
            try {
                return objectMapper.readTree(response.body());
            } catch (IOException e) {
                recordFailure("invalid response");
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
            }
        }
        if (code == 404) return null;
        if (code == 429) {
            long retryAfter = response.headers().firstValue("Retry-After").map(this::parseSeconds).orElse(3600L);
            rateLimitService.blockExternalRequests(retryAfter);
            recordFailure("rate limit reached");
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Online food search limit reached. Please try again later. Local search still works.");
        }
        if (code == 401 || code == 403) {
            recordFailure("API key rejected (HTTP " + code + ")");
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
        }
        if (code >= 500) throw new TemporaryFailure("USDA server error HTTP " + code);

        recordFailure("unexpected HTTP " + code);
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }

    private long parseSeconds(String value) {
        try {
            return Math.max(1, Long.parseLong(value.trim()));
        } catch (NumberFormatException e) {
            return 3600;
        }
    }

    private void recordFailure(String reason) {
        lastFailureTime = System.currentTimeMillis();
        lastFailureReason = reason;
        log.warn("USDA API request failed: {}", reason);
    }

    private static class TemporaryFailure extends RuntimeException {
        TemporaryFailure(String message) {
            super(message);
        }
    }

    // ---------------- reading the JSON ----------------

    /**
     * USDA uses slightly different JSON in search results and in food details,
     * so we accept both "nutrientNumber"/"value" and "nutrient.number"/"amount".
     * Nutrient numbers: 208 = energy (kcal), 203 = protein, 204 = fat, 205 = carbohydrate.
     */
    private OnlineFood parseFood(JsonNode node) {
        Map<String, Double> values = new HashMap<>();
        for (JsonNode n : node.path("foodNutrients")) {
            String number = n.path("nutrientNumber").asText(n.path("number").asText(n.path("nutrient").path("number").asText("")));
            JsonNode value = n.has("value") ? n.get("value") : n.get("amount");
            if (!number.isEmpty() && value != null && value.isNumber()) {
                values.putIfAbsent(number, value.asDouble());
            }
        }
        Double calories = firstPresent(values, "208", "958", "957"); // kcal, then Atwater energy values
        Double protein = values.get("203");
        Double fat = values.get("204");
        Double carbs = firstPresent(values, "205", "205.2");
        String description = node.path("description").asText("").trim();

        // Missing values are not treated as zero: such foods are not offered
        if (calories == null || protein == null || fat == null || carbs == null || description.isEmpty()) return null;

        String category = node.path("foodCategory").isTextual() ? node.path("foodCategory").asText()
                : node.path("foodCategory").path("description").asText(
                node.path("wweiaFoodCategory").path("wweiaFoodCategoryDescription").asText(""));
        return new OnlineFood(node.path("fdcId").asLong(), description, node.path("dataType").asText(""),
                category, calories, protein, fat, carbs, null);
    }

    private static Double firstPresent(Map<String, Double> values, String... keys) {
        for (String key : keys) {
            if (values.containsKey(key)) return values.get(key);
        }
        return null;
    }

    /** Converts USDA portions such as "1 cup" or "1 medium" into our units. */
    private List<FoodServing> parsePortions(JsonNode root) {
        Map<String, FoodServing> byUnit = new LinkedHashMap<>();
        for (JsonNode p : root.path("foodPortions")) {
            double grams = p.path("gramWeight").asDouble(0);
            double amount = p.path("amount").asDouble(1);
            if (amount <= 0) amount = 1;
            String measureName = p.path("measureUnit").path("name").asText("undetermined");
            String text = !"undetermined".equals(measureName) ? measureName
                    : p.path("modifier").asText(p.path("portionDescription").asText(""));
            String unit = unitFor(text.toLowerCase(Locale.ROOT).trim());
            if (unit == null || grams <= 0 || byUnit.containsKey(unit)) continue;

            String description = p.path("portionDescription").asText("");
            if (description.isBlank()) description = trimNumber(amount) + " " + text;
            byUnit.put(unit, new FoodServing(unit, description, grams / amount, "USDA FoodData Central", false));
        }
        return new ArrayList<>(byUnit.values());
    }

    private static String unitFor(String text) {
        if (text.startsWith("cup")) return "cup";
        if (text.startsWith("tbsp") || text.startsWith("tablespoon")) return "tbsp";
        if (text.startsWith("tsp") || text.startsWith("teaspoon")) return "tsp";
        if (text.startsWith("medium") || text.startsWith("piece") || text.startsWith("large")
                || text.startsWith("small") || text.startsWith("slice")) return "piece";
        return null;
    }

    private static String trimNumber(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
