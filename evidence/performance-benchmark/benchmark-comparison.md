# Benchmark Comparison – 50,000-Transaction PostgreSQL Run

**Execution Date:** 30 November 2026 (`10:12:19` – `10:15:48 +05:30`)  
**Workload:** Deterministic 50,000-operation mix (`DEPOSIT`, `WITHDRAWAL`, `TRANSFER`) across 60 temporary accounts (`WORKLOAD_SEED = 20261129L`), preceded by an unmeasured 500-transaction warmup (`1,440 ms`).

## 1. Results Summary

| Workers | Total | Success | Failed | Elapsed Time (ms) | TPS | Max Active Conn | Max Idle Conn | Max Awaiting Conn |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 50,000 | 50,000 | 0 | 123,551 | 404.69 | 1 | 3 | 0 |
| 5 | 50,000 | 50,000 | 0 | 28,507 | 1,753.94 | 5 | 2 | 0 |
| 10 | 50,000 | 50,000 | 0 | 23,113 | 2,163.25 | 10 | 0 | 0 |
| 20 | 50,000 | 50,000 | 0 | 25,532 | 1,958.25 | 10 | 0 | 10 |

## 2. Scaling Analysis

- **Best-performing configuration:** **10 workers** (`2,163.25 TPS`, `23,113 ms`).
- **1 to 5 workers:** Throughput increased from `404.69 TPS` to `1,753.94 TPS` (**~4.33x** speedup; elapsed time dropped by `76.93%`).
- **1 to 10 workers:** Throughput increased from `404.69 TPS` to `2,163.25 TPS` (**~5.35x** speedup; elapsed time dropped from `123,551 ms` to `23,113 ms`, an `81.29%` reduction).
- **10 to 20 workers:** Throughput decreased from `2,163.25 TPS` to `1,958.25 TPS` (**~9.48% reduction**; elapsed time increased from `23,113 ms` to `25,532 ms`, `+10.47%`).
- **Reliability:** All `200,000` measured transactions (`4 × 50,000`) succeeded with `0` failures.
