# Redis INCR vs Java Increment Race Condition

This project demonstrates two concepts:

1. **The race condition** in Java's `int++` under multi-threaded access.
2. **Why Redis `INCR` is thread-safe** and how it solves the same problem in distributed systems.

## The Problem

`count++` in Java is **NOT** atomic. It involves three steps:

```
READ  current value  (e.g., 5)
ADD   1              (5 + 1 = 6)
WRITE back           (count = 6)
```

When 10 threads do this simultaneously, they can interleave at step 1-2-3, causing **lost updates**.

## Project Structure

```
Redis_Incr_Race_Condition/
├── pom.xml
└── src/main/java/com/demo/
    ├── Main.java                  # Entry point
    ├── RaceConditionDemo.java     # Part 1: Java race condition
    └── RedisIncrDemo.java         # Part 2: Redis INCR thread safety
```

## Prerequisites

- Java 17+
- Maven 3.6+
- Docker (for running Redis)

## How to Run

### Step 1: Start Redis

```bash
docker run -d --name redis-incr-demo -p 6379:6379 redis
```

### Step 2: Build and Run

```bash
cd Redis_Incr_Race_Condition
mvn compile exec:java -Dexec.mainClass="com.demo.Main"
```

### Step 3: Clean Up

```bash
docker stop redis-incr-demo && docker rm redis-incr-demo
```

## What You Will See

### Part 1: Java Race Condition

| Method | Result | Correct? |
|--------|--------|----------|
| `int++` (unsafe) | ~987,xxx | **NO** - lost updates |
| `AtomicInteger` | 1,000,000 | Yes |
| `synchronized` | 1,000,000 | Yes |

### Part 2: Redis Thread Safety

| Method | Result | Correct? |
|--------|--------|----------|
| `Redis INCR` (atomic) | 1,000,000 | Yes |
| `GET + SET` (naive) | ~xxx,xxx | **NO** - lost updates |

## Why Redis INCR Is Thread-Safe

Redis uses a **single-threaded event loop**. All commands are executed one at a time in a queue:

```
Thread 1: INCR counter  -->  [Redis processes: counter=1]
Thread 2: INCR counter  -->  [Redis processes: counter=2]
Thread 3: INCR counter  -->  [Redis processes: counter=3]
...
```

Even though 50 threads send commands concurrently, Redis serializes them internally. This is fundamentally different from Java where threads execute on multiple CPU cores simultaneously.

## Real-World Use Cases

- **Rate limiting**: `INCR` + `EXPIRE` to count requests per time window
- **Page view counters**: atomic page hit counting
- **Distributed sequence generators**: unique ID generation
- **Inventory counters**: thread-safe stock decrement
