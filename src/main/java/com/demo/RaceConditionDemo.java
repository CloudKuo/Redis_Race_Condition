package com.demo;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Demonstrates the race condition in Java increment operations.
 *
 * The key issue: count++ is NOT atomic. It involves three steps:
 *   1. READ  the current value
 *   2. ADD   1 to the value
 *   3. WRITE the new value back
 *
 * When multiple threads do this concurrently, threads can interleave at step 1/2/3,
 * causing lost updates (race condition).
 */
public class RaceConditionDemo {

    private static final int THREAD_COUNT = 10;
    private static final int INCREMENTS_PER_THREAD = 100_000;
    private static final int EXPECTED = THREAD_COUNT * INCREMENTS_PER_THREAD; // 1,000,000

    // ---- Shared state ----
    private static int unsafeCount = 0;             // NOT thread-safe
    private static final AtomicInteger atomicCount = new AtomicInteger(0); // thread-safe
    private static final Object lock = new Object();
    private static int synchronizedCount = 0;       // thread-safe via synchronized

    public static void run() {
        System.out.println("=".repeat(60));
        System.out.println("  Part 1: Java Increment Race Condition Demo");
        System.out.println("=".repeat(60));
        System.out.printf("  Threads: %,d | Increments per thread: %,d | Expected total: %,d%n",
                THREAD_COUNT, INCREMENTS_PER_THREAD, EXPECTED);
        System.out.println("-".repeat(60));

        // --- Demo 1: Unsafe plain int++ ---
        runUnsafeDemo();

        // --- Demo 2: AtomicInteger (CAS-based, lock-free) ---
        runAtomicDemo();

        // --- Demo 3: synchronized block ---
        runSynchronizedDemo();

        System.out.println("=".repeat(60));
        System.out.println("  CONCLUSION:");
        System.out.println("  Plain int++ loses updates under concurrency.");
        System.out.println("  AtomicInteger and synchronized fix the race condition.");
        System.out.println("  But what about distributed systems? -> Redis INCR (Part 2)");
        System.out.println("=".repeat(60));
    }

    private static void runUnsafeDemo() {
        unsafeCount = 0;
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);

        long start = System.nanoTime();

        for (int t = 0; t < THREAD_COUNT; t++) {
            new Thread(() -> {
                for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                    unsafeCount++; // NOT atomic -> race condition!
                }
                latch.countDown();
            }).start();
        }

        try { latch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }

        long elapsed = (System.nanoTime() - start) / 1_000_000;
        int lost = EXPECTED - unsafeCount;

        System.out.println("[UNSAFE int++]");
        System.out.printf("  Result:  %,d (expected %,d) | Lost: %,d updates | %d ms%n",
                unsafeCount, EXPECTED, lost, elapsed);
        System.out.printf("  %s%n%n", lost > 0 ? "!! RACE CONDITION DETECTED !!" : "No loss (lucky run)");
    }

    private static void runAtomicDemo() {
        atomicCount.set(0);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);

        long start = System.nanoTime();

        for (int t = 0; t < THREAD_COUNT; t++) {
            new Thread(() -> {
                for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                    atomicCount.incrementAndGet(); // CAS-based, thread-safe
                }
                latch.countDown();
            }).start();
        }

        try { latch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }

        long elapsed = (System.nanoTime() - start) / 1_000_000;

        System.out.println("[SAFE AtomicInteger]");
        System.out.printf("  Result:  %,d (expected %,d) | Lost: 0 updates | %d ms%n",
                atomicCount.get(), EXPECTED, elapsed);
        System.out.printf("  %s%n%n", atomicCount.get() == EXPECTED ? "CORRECT - No race condition" : "No");
    }

    private static void runSynchronizedDemo() {
        synchronizedCount = 0;
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);

        long start = System.nanoTime();

        for (int t = 0; t < THREAD_COUNT; t++) {
            new Thread(() -> {
                for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                    synchronized (lock) {
                        synchronizedCount++; // synchronized -> thread-safe
                    }
                }
                latch.countDown();
            }).start();
        }

        try { latch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }

        long elapsed = (System.nanoTime() - start) / 1_000_000;

        System.out.println("[SAFE synchronized]");
        System.out.printf("  Result:  %,d (expected %,d) | Lost: 0 updates | %d ms%n",
                synchronizedCount, EXPECTED, elapsed);
        System.out.printf("  %s%n%n", synchronizedCount == EXPECTED ? "CORRECT - No race condition": "No");
    }
}
