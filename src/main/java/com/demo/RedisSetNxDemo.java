package com.demo;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.params.SetParams;

import java.time.Duration;

public class RedisSetNxDemo {

    private final JedisPool pool;

    public RedisSetNxDemo(JedisPool pool) {
        this.pool = pool;
    }

    /**
     * SET key value NX EX timeout
     * NX = only set if key does NOT exist
     * EX = expire in seconds
     *
     * Returns true if the key was set (lock acquired).
     * Returns false if key already exists (lock held by someone else).
     */
    public boolean tryLock(String key, String value, long timeoutSeconds) {
        try (Jedis jedis = pool.getResource()) {
            SetParams params = new SetParams().nx().ex((int) timeoutSeconds);
            String result = jedis.set(key, value, params);
            return "OK".equals(result);
        }
    }

    /**
     * Simple demo: simulate two threads trying to acquire the same lock.
     */
    public static void run(JedisPool pool) {
        System.out.println("=".repeat(60));
        System.out.println("  Part 3: Redis SET NX Demo (Distributed Lock)");
        System.out.println("=".repeat(60));

        RedisSetNxDemo demo = new RedisSetNxDemo(pool);
        String lockKey = "demo:lock:resource";

        // Thread 1 tries to acquire lock
        boolean lock1 = demo.tryLock(lockKey, "thread-1", 10);
        System.out.printf("  Thread 1 tryLock: %s%n", lock1 ? "ACQUIRED" : "FAILED");

        // Thread 2 tries to acquire the SAME lock
        boolean lock2 = demo.tryLock(lockKey, "thread-2", 10);
        System.out.printf("  Thread 2 tryLock: %s%n", lock2 ? "ACQUIRED" : "FAILED");

        // Thread 1 releases lock
        try (Jedis jedis = pool.getResource()) {
            jedis.del(lockKey);
        }
        System.out.println("  Thread 1 released lock.");

        // Thread 2 tries again
        boolean lock3 = demo.tryLock(lockKey, "thread-2", 10);
        System.out.printf("  Thread 2 tryLock (retry): %s%n", lock3 ? "ACQUIRED" : "FAILED");

        System.out.println();
        System.out.println("  Only one thread can hold the lock at a time.");
        System.out.println("=".repeat(60));
        System.out.println();
    }
}
