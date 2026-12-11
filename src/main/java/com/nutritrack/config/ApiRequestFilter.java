package com.nutritrack.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Runs before every /api/ request:
 * 1. Overload protection: only a limited number of API requests are processed at once.
 *    If the server is full for 2 seconds, the user gets "server is busy" (HTTP 503)
 *    instead of waiting forever.
 * 2. Private API responses are marked "no-store" so browsers do not cache them.
 * 3. Slow requests are written to the log.
 */
@Component
public class ApiRequestFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ApiRequestFilter.class);
    private static final long SLOW_REQUEST_MILLIS = 2000;

    private final Semaphore permits;

    public ApiRequestFilter(@Value("${app.max-concurrent-api-requests}") int maxConcurrent) {
        this.permits = new Semaphore(maxConcurrent);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean acquired;
        try {
            acquired = permits.tryAcquire(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            acquired = false;
        }
        if (!acquired) {
            log.warn("Server busy, rejected {} {}", request.getMethod(), request.getRequestURI());
            response.setStatus(503);
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":false,\"message\":\"The server is busy. Please try again shortly.\"}");
            return;
        }

        long start = System.currentTimeMillis();
        try {
            response.setHeader("Cache-Control", "no-store");
            chain.doFilter(request, response);
        } finally {
            permits.release();
            long took = System.currentTimeMillis() - start;
            if (took > SLOW_REQUEST_MILLIS) {
                log.warn("Slow request: {} {} took {} ms", request.getMethod(), request.getRequestURI(), took);
            }
        }
    }
}
