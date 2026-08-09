package com.demo;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Proves that Redis INCR is atomic and thread-safe.
 *
 * Redis runs all commands in a single-threaded event loop.
 * Even though 50 threads call INCR concurrently, Redis processes them
 * one at a time, so the result is always correct.
 *
 * This is why Redis is a popular choice for distributed counters,
 * rate limiters, and sequence generators.
 */
public class RedisIncrDemo {

    private static final int THREAD_COUNT = 50;
    private static final int INCREMENTS_PER_THREAD = 20_000;
    private static final int EXPECTED = THREAD_COUNT * INCREMENTS_PER_THREAD; // 1,000,000
    private static final String REDIS_KEY = "demo:incr:counter";

    public static void run(JedisPool pool) {
        System.out.println("=".repeat(60));
        System.out.println("  Part 2: Redis INCR Thread-Safety Demo");
        System.out.println("=".repeat(60));
        System.out.printf("  Threads: %,d | Increments per thread: %,d | Expected total: %,d%n",
                THREAD_COUNT, INCREMENTS_PER_THREAD, EXPECTED);
        System.out.println("-".repeat(60));

        // --- Demo 1: Redis INCR (atomic, single-threaded server) ---
        runRedisIncrDemo(pool);

        // --- Demo 2: Simulate non-atomic operations via GET+SET (race condition) ---
        runNaiveGetSetDemo(pool);
    }

    /**
     * Uses Redis INCR which is guaranteed atomic.
     * Redis processes commands single-threaded, so no interleaving is possible.
     */
    private static void runRedisIncrDemo(JedisPool pool) {
        try (Jedis jedis = pool.getResource()) {
            jedis.del(REDIS_KEY);
        }

        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        long start = System.nanoTime();

        for (int t = 0; t < THREAD_COUNT; t++) {
            final int threadId = t;
            executor.submit(() -> {
                try (Jedis jedis = pool.getResource()) {
                    for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                        jedis.incr(REDIS_KEY); // Atomic INCR!
                    }
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                    System.err.printf("  Thread %d error: %s%n", threadId, e.getMessage());
                } finally {
                    latch.countDown();
                }
            });
        }

        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        executor.shutdown();

        long elapsed = (System.nanoTime() - start) / 1_000_000;

        try (Jedis jedis = pool.getResource()) {
            long finalCount = Long.parseLong(jedis.get(REDIS_KEY));

            System.out.println("[Redis INCR - Atomic]");
            System.out.printf("  Result:  %,d (expected %,d) | Lost: %d updates | %d ms%n",
                    finalCount, EXPECTED, EXPECTED - finalCount, elapsed);
            if (errorCount.get() > 0) {
                System.out.printf("  WARNING: %d threads had connection errors (INCR didn't run for those)%n",
                        errorCount.get());
            }
            System.out.printf("  %s%n%n",
                    finalCount == EXPECTED ? "CORRECT - Redis INCR is thread-safe!"
                            : "UNEXPECTED: Redis INCR lost updates (this should not happen)");
        }
    }

    /**
     * Simulates a naive approach: GET, increment locally, SET back.
     * This is NOT atomic and will lose updates -- same race condition as Java int++.
     */
    private static void runNaiveGetSetDemo(JedisPool pool) {
        String key = "demo:naive:counter";

        try (Jedis jedis = pool.getResource()) {
            jedis.set(key, "0");
        }

        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);

        long start = System.nanoTime();

        for (int t = 0; t < THREAD_COUNT; t++) {
            final int threadId = t;
            executor.submit(() -> {
                try (Jedis jedis = pool.getResource()) {
                    for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                        // NOT atomic: GET -> increment -> SET
                        long current = Long.parseLong(jedis.get(key));
                        long newVal = current + 1;
                        jedis.set(key, String.valueOf(newVal));
                    }
                } catch (Exception e) {
                    System.err.printf("  Thread %d error: %s%n", threadId, e.getMessage());
                } finally {
                    latch.countDown();
                }
            });
        }

        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        executor.shutdown();

        long elapsed = (System.nanoTime() - start) / 1_000_000;

        try (Jedis jedis = pool.getResource()) {
            long finalCount = Long.parseLong(jedis.get(key));

            System.out.println("[GET+SET - NOT Atomic]");
            System.out.printf("  Result:  %,d (expected %,d) | Lost: %,d updates | %d ms%n",
                    finalCount, EXPECTED, EXPECTED - finalCount, elapsed);
            System.out.printf("  %s%n%n",
                    finalCount < EXPECTED ? "!! RACE CONDITION DETECTED !! Same problem as Java int++"
                            : "No loss (lucky run - but NOT reliable)");
        }
    }
}
