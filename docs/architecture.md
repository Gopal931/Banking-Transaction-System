# System Architecture — Banking Transaction Processing System

This document describes the runtime architecture and transaction-processing flow of the **Banking Transaction Processing System**, based on the implemented React frontend, Spring Boot backend, and PostgreSQL schema.

---

## 1. High-Level System Architecture

```mermaid
flowchart TD
    User["User Browser (Admin or Customer)"] --> ReactApp["React 19 + Vite + Material UI Frontend"]
    ReactApp -->|"REST JSON + Bearer JWT + Idempotency-Key (Axios)"| SecurityFilter["Spring Security Filter Chain (JwtAuthenticationFilter)"]

    SecurityFilter -->|"Stateless JWT & Role Check"| Controllers["REST Controllers"]
    SecurityFilter -->|"401 / 403 JSON Error"| ErrorHandler["GlobalExceptionHandler"]

    subgraph ControllersLayer ["Controllers Layer"]
        Controllers --> AuthCtrl["AuthController (/api/auth/**)"]
        Controllers --> CustCtrl["CustomerController (/api/customers/**)"]
        Controllers --> AcctCtrl["AccountController (/api/accounts/**)"]
        Controllers --> TxCtrl["TransactionController (/api/transactions/**)"]
        Controllers --> AdminCtrl["AdminActivation, AdminDashboard, AdminReports Controllers (/api/admin/**)"]
        Controllers --> HealthCtrl["Health & Database Controllers (/api/health, /api/v1/health/database)"]
    end

    AuthCtrl --> AuthSvc["AuthService & AuthPersistenceService"]
    AuthSvc --> MailSvc["SmtpEmailDeliveryService (Spring Mail)"]
    MailSvc -->|"SMTP"| Mailpit["Mailpit / SMTP Server"]

    CustCtrl --> CustSvc["CustomerService"]
    AcctCtrl --> AcctSvc["AccountService"]
    TxCtrl --> IdempSvc["IdempotentTransactionService"]

    IdempSvc -->|"Bounded Executor + Timeout"| ConcProc["ConcurrentTransactionProcessor"]
    ConcProc --> TxSvc["TransactionService (@Transactional)"]
    IdempSvc -->|"REQUIRES_NEW on Failure"| FailSvc["FailedTransactionService"]

    AdminCtrl --> AnalyticsSvc["AdminAnalyticsService & AdminReportsService"]
    Controllers -->|"Resource Ownership Checks"| OwnSvc["OwnershipAuthorizationService"]

    TxSvc --> JpaRepos["Spring Data JPA Repositories (PESSIMISTIC_WRITE)"]
    CustSvc --> JpaRepos
    AcctSvc --> JpaRepos
    AuthSvc --> JpaRepos
    FailSvc --> JpaRepos
    OwnSvc --> JpaRepos
    AnalyticsSvc --> JdbcRepos["NamedParameterJdbcTemplate Repositories"]

    JpaRepos --> Hikari["HikariCP Connection Pool (max-pool-size=10)"]
    JdbcRepos --> Hikari
    Hikari --> Postgres[("PostgreSQL (banking_db)")]
```

### Architecture Explanation
- **Frontend (`frontend/`):** A React 19 + Material UI single-page application served by Vite. All HTTP calls go through a central Axios client (`frontend/src/services/api.js`) that attaches the JWT `Authorization: Bearer <token>` header, handles `401` session expiration, and sends a client-generated `Idempotency-Key` on deposit, withdrawal, and transfer requests.
- **Security & Authorization (`backend/.../security/`):** `SecurityConfig` enforces stateless sessions (`SessionCreationPolicy.STATELESS`). `JwtAuthenticationFilter` validates Bearer tokens (including `revoked_jwt` checks) and populates `AuthenticatedUserPrincipal`. Endpoint rules and `@PreAuthorize` expressions restrict `/api/admin/**` to `ADMIN`, while `OwnershipAuthorizationService` ensures `CUSTOMER` users can access only their own customer, account, and transaction records.
- **Service & Concurrency Layer (`backend/.../service/`):**
  - `IdempotentTransactionService` validates `Idempotency-Key`, replays identical retries (`200 OK`), and rejects mismatched payloads (`409 Conflict`).
  - `ConcurrentTransactionProcessor` executes operations on a bounded `ThreadPoolExecutor` (`AsyncExecutorConfig`) with timeout protection.
  - `TransactionService` runs inside `@Transactional`, acquires pessimistic row locks (`AccountRepository.findByIdForUpdate`) in ascending account-ID order for transfers, updates balances, and writes `bank_transaction` + `transaction_audit` records.
  - `FailedTransactionService` records sanitized failures in an independent `Propagation.REQUIRES_NEW` transaction so audit entries survive primary rollbacks.
- **Data Access (`backend/.../repository/` & PostgreSQL):** Core CRUD and locking use Spring Data JPA (`hibernate.ddl-auto=validate`), while dashboard analytics and SQL reports use `NamedParameterJdbcTemplate` for database-side PostgreSQL aggregations through HikariCP (`BankingHikariPool`).

---

## 2. Transaction, Idempotency, Concurrency & Failure Auditing Flow

```mermaid
sequenceDiagram
    participant UI as "React Frontend"
    participant Sec as "Security & Ownership"
    participant Idemp as "IdempotentTransactionService"
    participant Exec as "ConcurrentTransactionProcessor"
    participant Tx as "TransactionService (@Transactional)"
    participant Fail as "FailedTransactionService (REQUIRES_NEW)"
    participant DB as "PostgreSQL (banking_db)"

    UI->>Sec: "POST /api/transactions/{deposit|withdraw|transfer} + JWT + Idempotency-Key"
    Sec-->>UI: "401 Unauthorized or 403 Forbidden (if invalid/unowned)"
    Sec->>Idemp: "Authorized request"

    Idemp->>DB: "Lookup existing transaction by Idempotency-Key"
    alt "Key already exists & payload matches"
        Idemp-->>UI: "200 OK (Replayed original TransactionResponse)"
    else "Key already exists & payload differs"
        Idemp-->>UI: "409 Conflict"
    else "New key or no key"
        Idemp->>Exec: "Submit operation to bounded executor"
        Exec->>Tx: "Start @Transactional worker"
        Tx->>DB: "SELECT ... FOR UPDATE (ascending ID order for transfers)"
        alt "Valid balance & active account(s)"
            Tx->>DB: "UPDATE account, INSERT bank_transaction & transaction_audit"
            Tx-->>Idemp: "Commit & return TransactionResponse"
            Idemp-->>UI: "201 Created"
        else "Concurrent duplicate key race (DataIntegrityViolationException)"
            Tx-->>Idemp: "Rollback duplicate worker transaction"
            Idemp->>DB: "Fetch committed winner by Idempotency-Key"
            Idemp-->>UI: "200 OK (Replay) or 409 Conflict"
        else "Insufficient funds / Inactive / Not found / Error"
            Tx-->>Idemp: "Rollback worker transaction"
            Idemp->>Fail: "Record sanitized failure in REQUIRES_NEW tx"
            Fail->>DB: "INSERT INTO failed_transaction & COMMIT"
            Idemp-->>UI: "400 / 404 / 409 / 503 via GlobalExceptionHandler"
        end
    end
```

### Flow Explanation
- **Idempotency Replay:** Retrying a request with the same `Idempotency-Key` and identical payload returns the original `TransactionResponse` with HTTP `200 OK` without mutating balances. Reusing a key with a different amount, account, or description returns `409 Conflict`.
- **Concurrency Control:** `AccountRepository.findByIdForUpdate` issues a `PESSIMISTIC_WRITE` row lock so concurrent withdrawals on the same account serialize safely, and transfers lock the lower `account.id` before the higher `account.id` to prevent deadlocks.
- **Rollback & Failure Auditing:** When a business rule fails (e.g., `InsufficientFundsException` or `FROZEN` account), `TransactionService` rolls back the balance change, `bank_transaction`, and `transaction_audit`, while `FailedTransactionService` commits a sanitized entry to `failed_transaction` in a separate `REQUIRES_NEW` transaction.
