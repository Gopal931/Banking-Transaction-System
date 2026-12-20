# Bottleneck Analysis – 50,000-Transaction PostgreSQL Benchmark

## 1. Observed Facts (From `HikariPoolMXBean` 50 ms Sampling & Benchmark Results)

- **HikariCP configured pool limit (`application.properties`):** `spring.datasource.hikari.maximum-pool-size=10`.
- **Maximum active connections observed:** `10` (reached at both `10` workers and `20` workers).
- **At `10` workers:**
  - `maxActiveConnections = 10`
  - `maxIdleConnections = 0`
  - `maxThreadsAwaitingConnection = 0`
  - Throughput peaked at **`2,163.25 TPS`** (`23,113 ms`).
- **At `20` workers:**
  - `maxActiveConnections = 10`
  - `maxIdleConnections = 0`
  - `maxThreadsAwaitingConnection = 10`
  - Throughput decreased from **`2,163.25 TPS`** (at `10` workers) to **`1,958.25 TPS`** (at `20` workers), a **~9.48%** reduction.

*(Note: HikariCP metrics were sampled on the coordinator thread at a `50 ms` interval using `HikariPoolMXBean`; recorded peaks represent sampled observations during execution rather than guaranteed instantaneous maxima.)*

## 2. Interpretation

- **Connection-Pool Contention (Directly Supported):** At `20` workers, all `10` HikariCP connections were active (`maxActiveConnections = 10`, `maxIdleConnections = 0`) and up to `10` worker threads were observed waiting for a connection (`maxThreadsAwaitingConnection = 10`), whereas at `10` workers `maxThreadsAwaitingConnection` was `0`. This confirms that HikariCP's `maximum-pool-size=10` capped database concurrency at 10 active connections and introduced pool-wait contention for the extra 10 threads.
- **Additional Contributing Factors:** Connection-pool contention is not necessarily the sole cause of the `10 -> 20` worker throughput drop. Other plausible contributors include:
  - PostgreSQL row-level pessimistic lock contention (`SELECT ... FOR NO KEY UPDATE`) across the 60-account pool, especially on `TRANSFER` operations locking two accounts.
  - CPU thread context-switching overhead with 20 active JVM worker threads competing alongside PostgreSQL backend processes.
  - PostgreSQL WAL/fsync commit serialization on disk.
