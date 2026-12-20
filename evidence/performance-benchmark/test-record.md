# Test Record – Phase 6, Step 6.6.2 (50,000-Transaction Performance Benchmark)

- **Test Class:** `backend/src/test/java/com/newgen/banking/performance/TransactionBenchmarkRunnerTest.java`
- **Maven Command:** `.\backend\mvnw.cmd -f backend\pom.xml test -Dtest=TransactionBenchmarkRunnerTest -DrunBenchmark=true`
- **Execution Date / Time:** `2026-11-30T10:12:19` – `10:15:48 +05:30`
- **Warmup:** `500` unmeasured operations (`4` workers, separate warmup customer & `10` temporary accounts, `1,440 ms`, excluded from measured TPS)
- **Measured Configurations:** `1`, `5`, `10`, and `20` workers (`50,000` deterministic operations each across `60` temporary accounts; `200,000` total measured transactions)
- **Total Successful Measured Transactions:** `200,000` (`0` failures)
- **Surefire Result:** `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 218.1 s` (`218.109 s` in XML)
- **Build Status:** **`BUILD SUCCESS`**

## Preserved Evidence Files
- `benchmark-results.csv`
- `benchmark-comparison.md`
- `bottleneck-analysis.md`
- `com.newgen.banking.performance.TransactionBenchmarkRunnerTest.txt`
- `TEST-com.newgen.banking.performance.TransactionBenchmarkRunnerTest.xml`
- `database-cleanup-verification.txt`
- `test-record.md`

## Missing Evidence / Limitations
- **`raw-benchmark-output.txt`:** Unavailable as a standalone file because raw Maven console stdout was not redirected to disk during the `10:15:48 +05:30` execution (not reconstructed/fabricated). The test's `<system-out>` log and CSV summary are preserved inside `TEST-com.newgen.banking.performance.TransactionBenchmarkRunnerTest.xml`.
- **`database-cleanup-verification.txt`:** Marked `PARTIALLY VERIFIED` (`remaining_customers = 0` and `remaining_accounts = 0` confirmed in pgAdmin; `remaining_bench_transactions` and `remaining_bench_audits` post-cleanup verification counts remain `PENDING`). Read-only SQL verification queries are documented in the file.
- **HikariCP metrics:** Sampled at `50 ms` intervals on the coordinator thread (`HikariPoolMXBean`), representing sampled peaks rather than guaranteed instantaneous maxima.
