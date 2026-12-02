# Performance Benchmark — 50,000-Transaction PostgreSQL Run

**Related Evidence & Source Files:**
- [Benchmark Runner (TransactionBenchmarkRunnerTest.java)](../../backend/src/test/java/com/newgen/banking/performance/TransactionBenchmarkRunnerTest.java)
- [Benchmark Results CSV](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/benchmark-results.csv)
- [Benchmark Comparison](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/benchmark-comparison.md)
- [Bottleneck Analysis](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/bottleneck-analysis.md)
- [Benchmark Test Record](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/test-record.md)
- [Database Pool Configuration (application.properties)](../../backend/src/main/resources/application.properties)

---

## 1. Benchmark Overview

### Why Performance Testing Matters in a Banking System
A banking system must maintain ACID correctness (pessimistic locking, balance checks, and audit logging) without collapsing under concurrent traffic. Measuring throughput across increasing thread counts reveals how well the application and database scale and where contention begins.

### Workload Design (`50,000` Transactions)
From [TransactionBenchmarkRunnerTest.java](../../backend/src/test/java/com/newgen/banking/performance/TransactionBenchmarkRunnerTest.java):
- **Why 50,000 transactions:** Satisfies the Section 8 scale requirement (`>= 50,000` transactions) so JVM warmup effects, HikariCP pool behavior, and PostgreSQL commit/lock contention are meaningfully exercised.
- **Deterministic Workload:** `generateDeterministicWorkload(50_000, 60, 20261129L)` generates a fixed, reusable list of `50,000` operations (`DEPOSIT`, `WITHDRAWAL`, and `TRANSFER` in equal 1/3 proportions, `$1.00`–`$25.00`) across `60` isolated temporary accounts (`$1,000,000.00` opening balance each).
- **Warmup:** Preceded by an unmeasured `500`-transaction warmup (`4` workers, `10` accounts, `1,440 ms`).
- **Bounded Execution:** Each run uses a fixed `ThreadPoolExecutor` (`workerCount` threads, `ArrayBlockingQueue<>(100)`) with a `Semaphore(workerCount + 80)` for backpressure, executed on **30 November 2026** (`10:12:19` – `10:15:48 +05:30`).

---

## 2. Benchmark Results

Verified directly against [benchmark-results.csv](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/benchmark-results.csv):

| Workers | Transactions | Success | Failed | Elapsed Time (ms) | TPS | Max Active Conn | Max Idle Conn | Max Awaiting Conn |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `1` | `50,000` | `50,000` | `0` | `123,551` | `404.69` | `1` | `3` | `0` |
| `5` | `50,000` | `50,000` | `0` | `28,507` | `1,753.94` | `5` | `2` | `0` |
| `10` | `50,000` | `50,000` | `0` | `23,113` | `2,163.25` | `10` | `0` | `0` |
| `20` | `50,000` | `50,000` | `0` | `25,532` | `1,958.25` | `10` | `0` | `10` |

```mermaid
xychart-beta
    title "Throughput (TPS) by Worker Thread Count (50,000 Transactions)"
    x-axis ["1 Worker", "5 Workers", "10 Workers", "20 Workers"]
    y-axis "Transactions Per Second (TPS)" 0 --> 2500
    bar [404.69, 1753.94, 2163.25, 1958.25]
```

- **Total Measured Transactions:** `200,000` (`4 × 50,000`), with `0` failures (`100%` success rate).

---

## 3. Performance Analysis

- **1 to 5 Workers:** Throughput rose from `404.69 TPS` (`123,551 ms`) to `1,753.94 TPS` (`28,507 ms`) — a **~4.33x** speedup (`76.93%` elapsed-time reduction) because concurrent threads overlap database round-trips and disk commits instead of executing serially.
- **5 to 10 Workers:** Throughput increased further to **`2,163.25 TPS`** (`23,113 ms`) — a **~5.35x** speedup over 1 worker (`81.29%` elapsed-time reduction), utilizing all `10` available database connections without any connection-pool queueing.
- **10 to 20 Workers:** Throughput **decreased** from `2,163.25 TPS` to `1,958.25 TPS` (`25,532 ms`) — a **~9.48% TPS reduction** (`+10.47%` elapsed time).
- **Why 10 Workers Peaked:** `10` workers matched the configured HikariCP `maximum-pool-size=10` 1:1, maximizing parallel database execution without threads stalling in the connection pool wait queue.

---

## 4. Database Connection Pool Analysis

From [application.properties](../../backend/src/main/resources/application.properties):
- `spring.datasource.hikari.pool-name=BankingHikariPool`
- `spring.datasource.hikari.maximum-pool-size=10`
- `spring.datasource.hikari.minimum-idle=2`
- `spring.datasource.hikari.connection-timeout=30000`

### Observed HikariCP Metrics (`50 ms` `HikariPoolMXBean` Sampling)
- **At `10` workers:** `maxActiveConnections = 10`, `maxIdleConnections = 0`, `maxThreadsAwaitingConnection = 0`.
- **At `20` workers:** `maxActiveConnections = 10`, `maxIdleConnections = 0`, `maxThreadsAwaitingConnection = 10`.

When `20` worker threads run concurrently against a `10`-connection pool, at most `10` threads can hold database connections at any instant while the remaining `10` threads block waiting for a connection to be returned (`maxThreadsAwaitingConnection = 10`), adding scheduling and wait overhead without increasing database concurrency.

---

## 5. Bottleneck Analysis

### Confirmed Bottleneck (Directly Supported by Evidence)
- **HikariCP Connection-Pool Saturation:** The `50 ms` `HikariPoolMXBean` samples prove that `maximum-pool-size=10` was 100% saturated at both `10` and `20` workers, and that `20` workers introduced up to `10` threads waiting for a connection (`0` waiting at `10` workers).

### Additional Plausible Contributors (Not Directly Measured)
As noted in [bottleneck-analysis.md](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/bottleneck-analysis.md), connection-pool saturation is not necessarily the sole contributor to the `10 -> 20` worker drop. Other plausible factors include:
- PostgreSQL row-level pessimistic lock contention (`SELECT ... FOR UPDATE`) across the 60-account pool, especially on `TRANSFER` operations locking two accounts.
- JVM and OS context-switching overhead across 20 worker threads.
- PostgreSQL WAL/fsync commit serialization on disk.

### Measurement Limitations
- **No per-transaction latency percentiles:** `p50`, `p95`, and `p99` latencies were not recorded.
- **Sampling interval:** `HikariPoolMXBean` was polled every `50 ms` on the coordinator thread, so recorded peaks represent sampled observations rather than guaranteed instantaneous maxima.
- **No PostgreSQL internal counters:** Direct `pg_locks`, `pg_stat_activity`, CPU, and disk I/O metrics were not captured during the run.

---

## 6. Conclusion

The optimal observed configuration for the current system setup is **10 worker threads**, achieving **`2,163.25 TPS`** (`23,113 ms` for `50,000` transactions) with zero failures and zero connection-pool wait. Simply adding more application threads (`20` workers) does not improve throughput once the downstream resource limit (`maximum-pool-size=10`) is saturated; instead, extra threads queue for connections and add contention overhead, reducing throughput by `~9.48%`.
