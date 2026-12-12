package com.nutritrack;

import com.nutritrack.service.CacheService;
import com.nutritrack.util.ExpiringCache;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CacheTest {

    @Test
    void entriesExpire() throws InterruptedException {
        ExpiringCache<String, String> cache = new ExpiringCache<>(10, 50);
        cache.put("rice", "found");
        assertEquals("found", cache.get("rice"));
        Thread.sleep(80);
        assertNull(cache.get("rice"));
    }

    @Test
    void cacheNeverGrowsPastMaxEntries() {
        ExpiringCache<Integer, Integer> cache = new ExpiringCache<>(5, 60_000);
        for (int i = 0; i < 100; i++) cache.put(i, i);
        assertEquals(5, cache.size());
    }

    @Test
    void negativeCacheRemembersEmptySearches() {
        CacheService service = new CacheService(100, 30, 10);
        assertFalse(service.isKnownNoResult("xyzfood"));
        service.putNoResult("xyzfood");
        assertTrue(service.isKnownNoResult("xyzfood"));
    }

    /** 50 threads ask for the same thing at once: the slow task must run only once. */
    @Test
    void identicalRequestsShareOneCall() throws Exception {
        CacheService service = new CacheService(100, 30, 10);
        AtomicInteger apiCalls = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(50);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return service.runOnce("search:quinoa", () -> {
                    apiCalls.incrementAndGet();
                    Thread.sleep(300); // pretend the API is slow
                    return "quinoa results";
                }, 5);
            }));
        }
        start.countDown();
        for (Future<String> f : results) assertEquals("quinoa results", f.get(10, TimeUnit.SECONDS));
        pool.shutdown();

        assertEquals(1, apiCalls.get());
    }
}
