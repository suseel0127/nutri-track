package com.nutritrack.service;

import com.nutritrack.exception.ApiException;
import com.nutritrack.util.ExpiringCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simple counters that protect:
 * - the free USDA API quota (whole application per hour, and each user per minute)
 * - the login form (too many wrong passwords block that email / IP address for a while)
 */
@Service
public class RateLimitService {

    private static final Logger log = LoggerFactory.getLogger(RateLimitService.class);

    private final int requestsPerHour;
    private final int requestsPerUserPerMinute;
    private final int maxLoginFailures;

    // Application-wide counter for the current hour
    private long hourWindowStart = System.currentTimeMillis();
    private int requestsThisHour = 0;
    // Set when USDA answers "429 Too Many Requests"
    private volatile long externalBlockedUntil = 0;

    private final ExpiringCache<Long, AtomicInteger> userRequestCounts;
    private final ExpiringCache<String, AtomicInteger> loginFailures;

    public RateLimitService(@Value("${usda.requests-per-hour}") int requestsPerHour,
                            @Value("${usda.requests-per-user-per-minute}") int requestsPerUserPerMinute,
                            @Value("${login.max-failures}") int maxLoginFailures,
                            @Value("${login.block-minutes}") int blockMinutes) {
        this.requestsPerHour = requestsPerHour;
        this.requestsPerUserPerMinute = requestsPerUserPerMinute;
        this.maxLoginFailures = maxLoginFailures;
        this.userRequestCounts = new ExpiringCache<>(5000, 60_000);
        this.loginFailures = new ExpiringCache<>(10_000, blockMinutes * 60_000L);
    }

    /** Call before every request to the USDA API. Throws if a limit has been reached. */
    public void checkExternalRequest(long userId) {
        if (System.currentTimeMillis() < externalBlockedUntil) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Online food search limit reached. Please try again later. Local search still works.");
        }

        AtomicInteger userCount = userRequestCounts.get(userId);
        if (userCount == null) {
            userCount = new AtomicInteger();
            userRequestCounts.put(userId, userCount);
        }
        if (userCount.incrementAndGet() > requestsPerUserPerMinute) {
            log.warn("Per-user online search limit reached for user {}", userId);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "You are searching online too quickly. Please wait a minute.");
        }

        synchronized (this) {
            long now = System.currentTimeMillis();
            if (now - hourWindowStart > 3_600_000) {
                hourWindowStart = now;
                requestsThisHour = 0;
            }
            if (requestsThisHour >= requestsPerHour) {
                log.warn("Application-wide hourly USDA request limit reached");
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Online food search limit reached for this hour. Local search still works.");
            }
            requestsThisHour++;
        }
    }

    /** USDA told us to slow down: stop calling it until the given time. */
    public void blockExternalRequests(long seconds) {
        externalBlockedUntil = System.currentTimeMillis() + seconds * 1000;
        log.warn("USDA API rate limit response received, pausing online search for {} seconds", seconds);
    }

    // ---------- login protection ----------

    public boolean isLoginBlocked(String key) {
        AtomicInteger failures = loginFailures.get(key);
        return failures != null && failures.get() >= maxLoginFailures;
    }

    public void recordLoginFailure(String key) {
        AtomicInteger failures = loginFailures.get(key);
        if (failures == null) {
            failures = new AtomicInteger();
            loginFailures.put(key, failures);
        }
        failures.incrementAndGet();
    }

    public void clearLoginFailures(String key) {
        loginFailures.remove(key);
    }
}
