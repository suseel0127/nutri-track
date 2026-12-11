package com.nutritrack.service;

import com.nutritrack.dto.Responses.OnlineFood;
import com.nutritrack.exception.ApiException;
import com.nutritrack.util.ExpiringCache;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.*;

/**
 * Temporary in-memory caches for the online food search, and protection against
 * many users asking the USDA API for the same thing at the same moment.
 */
@Service
public class CacheService {

    /** Online search results, so the same search does not call the API again for a while. */
    private final ExpiringCache<String, List<OnlineFood>> onlineSearchResults;

    /** Negative cache: searches that found nothing, remembered for a short time. */
    private final ExpiringCache<String, Boolean> noResultSearches;

    /** Requests to the USDA API that are running right now. */
    private final ConcurrentHashMap<String, CompletableFuture<Object>> inFlight = new ConcurrentHashMap<>();

    public CacheService(@Value("${cache.max-entries}") int maxEntries,
                        @Value("${cache.search-minutes}") int searchMinutes,
                        @Value("${cache.no-result-minutes}") int noResultMinutes) {
        this.onlineSearchResults = new ExpiringCache<>(maxEntries, searchMinutes * 60_000L);
        this.noResultSearches = new ExpiringCache<>(maxEntries, noResultMinutes * 60_000L);
    }

    public List<OnlineFood> getOnlineResults(String term) {
        return onlineSearchResults.get(term);
    }

    public void putOnlineResults(String term, List<OnlineFood> results) {
        onlineSearchResults.put(term, results);
    }

    public boolean isKnownNoResult(String term) {
        return noResultSearches.get(term) != null;
    }

    public void putNoResult(String term) {
        noResultSearches.put(term, Boolean.TRUE);
    }

    /**
     * Request coalescing (prevents a "cache stampede").
     * If 1000 users search "quinoa" at the same time, only the first request calls the API.
     * The others wait (at most waitSeconds) for that same result instead of calling the API again.
     */
    @SuppressWarnings("unchecked")
    public <T> T runOnce(String key, Callable<T> task, int waitSeconds) {
        CompletableFuture<Object> myFuture = new CompletableFuture<>();
        CompletableFuture<Object> running = inFlight.putIfAbsent(key, myFuture);

        if (running != null) {
            // Another request is already doing this work: wait for its result
            try {
                return (T) running.get(waitSeconds, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Online search is busy. Please try again.");
            } catch (ExecutionException e) {
                throw toApiException(e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Online search was interrupted.");
            }
        }

        // This request does the work and shares the result
        try {
            T result = task.call();
            myFuture.complete(result);
            return result;
        } catch (Exception e) {
            myFuture.completeExceptionally(e);
            throw toApiException(e);
        } finally {
            inFlight.remove(key, myFuture);
        }
    }

    private ApiException toApiException(Throwable e) {
        if (e instanceof ApiException apiException) return apiException;
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "Online food search is temporarily unavailable. You can continue searching foods in our local database.");
    }
}
