package com.demo;

import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

public class Main {

    private static final String REDIS_HOST = "localhost";
    private static final int REDIS_PORT = 6379;

    public static void main(String[] args) {
        System.out.println();
        System.out.println("  Redis INCR vs Java Increment Race Condition Demo");
        System.out.println("  =================================================");
        System.out.println();

        // Part 1: Show the race condition in plain Java
        // RaceConditionDemo.run();

        // Shared Redis connection pool
        JedisPool pool = createPool();

        // Part 2: Show how Redis INCR solves this for distributed systems
        // try {
        //     RedisIncrDemo.run(pool);
        // } catch (Exception e) {
        //     System.err.println("  Redis connection failed. Make sure Redis is running:");
        //     System.err.println("    docker run -d --name redis-demo -p 6379:6379 redis");
        //     System.err.println();
        //     System.err.println("  Error: " + e.getMessage());
        // }

        // Part 3: SET NX demo (distributed lock)
        try {
            RedisSetNxDemo.run(pool);
        } catch (Exception e) {
            System.err.println("  SET NX demo failed: " + e.getMessage());
        }

        // Part 4: Shopping cart race condition (HSET)
        try {
            RedisCartDemo.run(pool);
        } catch (Exception e) {
            System.err.println("  Cart demo failed: " + e.getMessage());
        }

        pool.close();
        System.out.println("Done.");
    }

    private static JedisPool createPool() {
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxTotal(55);
        config.setMaxIdle(55);
        config.setMinIdle(10);
        config.setMaxWaitMillis(10_000);
        config.setTestOnBorrow(true);
        config.setTestWhileIdle(true);
        return new JedisPool(config, REDIS_HOST, REDIS_PORT, 10_000);
    }
}
