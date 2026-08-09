package com.demo;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * ============================================================
 * Shopping Cart Race Condition Demo using Redis HSET
 * ============================================================
 *
 * Scenario:
 *   A user has a shopping cart stored as a Redis Hash.
 *   Two threads (e.g., two browser tabs, or two microservices)
 *   simultaneously try to add items to the same cart.
 *
 * ============================================================
 * THE RACE CONDITION (HSET with read-modify-write)
 * ============================================================
 *
 *   Thread A (adding apple):         Thread B (adding banana):
 *   ─────────────────────────────    ─────────────────────────────
 *   1. HGET cart:user1               1. HGET cart:user1
 *      → {apple: 0, banana: 0}         → {apple: 0, banana: 0}
 *
 *   2. Local: apple = 0 + 1 = 1     2. Local: banana = 0 + 1 = 1
 *
 *   3. HSET cart:user1 apple 1       3. HSET cart:user1 banana 1
 *      → {apple: 1, banana: 0}         → {apple: 0, banana: 1}  ← OVERWRITES!
 *
 *   Final result: {apple: 0, banana: 1}
 *   Thread A's update is LOST!
 *
 * ============================================================
 * THE FIX: Use HINCRBY (atomic operation)
 * ============================================================
 *
 *   Thread A (adding apple):         Thread B (adding banana):
 *   ─────────────────────────────    ─────────────────────────────
 *   1. HINCRBY cart:user1 apple 1    1. HINCRBY cart:user1 banana 1
 *
 *   Redis processes these ONE AT A TIME (single-threaded):
 *   → apple becomes 1, THEN banana becomes 1
 *
 *   Final result: {apple: 1, banana: 1}  ← CORRECT!
 *
 * ============================================================
 * WHY THIS MATTERS IN REAL WORLD
 * ============================================================
 *
 *   - User opens the same shopping cart in two browser tabs
 *   - User clicks "Add to Cart" in both tabs simultaneously
 *   - Without atomic operations, one item silently disappears
 *   - User complains: "I added 2 items but only 1 shows up!"
 *
 *   Same issue applies to:
 *   - Inventory stock updates (two orders for the same item)
 *   - Like/upvote counters (two users upvote at the same time)
 *   - Wallet balance (two transactions at the same time)
 */

public class RedisCartDemo {

    private static final String CART_KEY = "cart:user1";

    public static void run(JedisPool pool) {
        System.out.println("=".repeat(60));
        System.out.println("  Part 4: Shopping Cart Race Condition (HSET)");
        System.out.println("=".repeat(60));
        System.out.println();

        // --- Demo 1: Race condition with HSET ---
        runHsetRaceCondition(pool);

        // --- Demo 2: Fix with HINCRBY ---
        runHincrbyFix(pool);
    }

    /**
     * Simulates the race condition.
     * Two threads both READ the cart, ADD items locally, then WRITE back.
     * One thread's write overwrites the other's — data is lost.
     */
    private static void runHsetRaceCondition(JedisPool pool) {
        System.out.println("-".repeat(60));
        System.out.println("  Demo 1: HSET Race Condition (READ → MODIFY → WRITE)");
        System.out.println("-".repeat(60));

        // Reset cart
        try (Jedis jedis = pool.getResource()) {
            jedis.del(CART_KEY);
            jedis.hset(CART_KEY, "apple", "0");
            jedis.hset(CART_KEY, "banana", "0");
        }

        System.out.println("  Initial cart: {apple: 0, banana: 0}");
        System.out.println("  Thread A will add 1 apple (x100)");
        System.out.println("  Thread B will add 1 apple (x100)");
        System.out.println("  Expected final: {apple: 200, banana: 0}");
        System.out.println();

        CountDownLatch latch = new CountDownLatch(2);
        int[] threadAError = {0};

        // Thread A: add 100 apples (one at a time via read-modify-write)
        new Thread(() -> {
            try (Jedis jedis = pool.getResource()) {
                for (int i = 0; i < 100; i++) {
                    // NOT atomic: READ → MODIFY → WRITE
                    Map<String, String> cart = jedis.hgetAll(CART_KEY);
                    int appleQty = Integer.parseInt(cart.getOrDefault("apple", "0"));
                    appleQty += 1;
                    jedis.hset(CART_KEY, "apple", String.valueOf(appleQty));
                }
            } catch (Exception e) {
                threadAError[0]++;
                System.err.println("  Thread A error: " + e.getMessage());
            } finally {
                latch.countDown();
            }
        }, "Thread-A").start();

        // Thread B: add 100 apple (one at a time via read-modify-write)
        new Thread(() -> {
            try (Jedis jedis = pool.getResource()) {
                for (int i = 0; i < 100; i++) {
                    // NOT atomic: READ → MODIFY → WRITE
                    Map<String, String> cart = jedis.hgetAll(CART_KEY);
                    int appleQty = Integer.parseInt(cart.getOrDefault("apple", "0"));
                    appleQty += 1;
                    jedis.hset(CART_KEY, "apple", String.valueOf(appleQty));
                }
            } catch (Exception e) {
                System.err.println("  Thread B error: " + e.getMessage());
            } finally {
                latch.countDown();
            }
        }, "Thread-B").start();

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Check result
        try (Jedis jedis = pool.getResource()) {
            Map<String, String> finalCart = jedis.hgetAll(CART_KEY);
            int finalApple = Integer.parseInt(finalCart.getOrDefault("apple", "0"));
            int finalBanana = Integer.parseInt(finalCart.getOrDefault("banana", "0"));

            System.out.println("  Final cart:       {apple: " + finalApple + ", banana: " + finalBanana + "}");
            System.out.println("  Expected:         {apple: 200, banana: 0}");

            boolean appleLost = finalApple < 200;
            boolean bananaLost = finalBanana < 0;

            if (appleLost || bananaLost) {
                System.out.println("  !! RACE CONDITION DETECTED !!");
                if (appleLost) System.out.println("     Apple:  lost " + (200 - finalApple) + " items");
                if (bananaLost) System.out.println("     Banana: lost " + (0 - finalBanana) + " items");
                System.out.println("  Reason: HGET + local modify + HSET is NOT atomic.");
                System.out.println("          Thread A's write was overwritten by Thread B.");
            } else {
                System.out.println("  No loss (lucky run — but NOT reliable!)");
            }
        }
        System.out.println();
    }

    /**
     * Fixes the race condition using HINCRBY.
     * HINCRBY is an atomic command — no read-modify-write needed.
     * Redis processes it in a single step, so no interleaving is possible.
     */
    private static void runHincrbyFix(JedisPool pool) {
        System.out.println("-".repeat(60));
        System.out.println("  Demo 2: HINCRBY Fix (Atomic Operation)");
        System.out.println("-".repeat(60));

        // Reset cart
        try (Jedis jedis = pool.getResource()) {
            jedis.del(CART_KEY);
            jedis.hset(CART_KEY, "apple", "0");
            jedis.hset(CART_KEY, "banana", "0");
        }

        System.out.println("  Initial cart: {apple: 0, banana: 0}");
        System.out.println("  Thread A will HINCRBY apple 1 (x100)");
        System.out.println("  Thread B will HINCRBY apple 1 (x100)");
        System.out.println("  Expected final: {apple: 200, banana: 0}");
        System.out.println();

        CountDownLatch latch = new CountDownLatch(2);

        // Thread A: add 100 apples using HINCRBY (atomic)
        new Thread(() -> {
            try (Jedis jedis = pool.getResource()) {
                for (int i = 0; i < 100; i++) {
                    jedis.hincrBy(CART_KEY, "apple", 1); // Atomic!
                }
            } catch (Exception e) {
                System.err.println("  Thread A error: " + e.getMessage());
            } finally {
                latch.countDown();
            }
        }, "Thread-A").start();

        // Thread B: add 100 apple using HINCRBY (atomic)
        new Thread(() -> {
            try (Jedis jedis = pool.getResource()) {
                for (int i = 0; i < 100; i++) {
                    jedis.hincrBy(CART_KEY, "apple", 1); // Atomic!
                }
            } catch (Exception e) {
                System.err.println("  Thread B error: " + e.getMessage());
            } finally {
                latch.countDown();
            }
        }, "Thread-B").start();

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Check result
        try (Jedis jedis = pool.getResource()) {
            Map<String, String> finalCart = jedis.hgetAll(CART_KEY);
            int finalApple = Integer.parseInt(finalCart.getOrDefault("apple", "0"));
            int finalBanana = Integer.parseInt(finalCart.getOrDefault("banana", "0"));

            System.out.println("  Final cart:       {apple: " + finalApple + ", banana: " + finalBanana + "}");
            System.out.println("  Expected:         {apple: 200, banana: 0}");
            System.out.println("  " + (finalApple == 200 && finalBanana == 0
                    ? "CORRECT - No race condition! HINCRBY is atomic."
                    : "UNEXPECTED - this should not happen"));
        }
        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("  KEY TAKEAWAY:");
        System.out.println("  HSET (or any read-modify-write) is NOT atomic.");
        System.out.println("  HINCRBY is atomic — use it for counters.");
        System.out.println("  For complex updates, use Lua scripts or WATCH/MULTI.");
        System.out.println("=".repeat(60));
    }
}
