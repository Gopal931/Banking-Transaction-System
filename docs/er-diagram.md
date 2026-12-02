# Entity Relationship (ER) Diagram — Banking Transaction Processing System

This ER diagram reflects the actual PostgreSQL tables, primary keys, foreign keys, unique constraints, and relationships defined in `database/schema.sql` and `database/phase-8-auth-schema.sql`, and mapped by the JPA entities under `backend/src/main/java/com/newgen/banking/model/`.

---

## Entity Relationship Diagram

```mermaid
erDiagram
    CUSTOMER {
        BIGINT id PK
        VARCHAR first_name
        VARCHAR last_name
        VARCHAR email UK "uq_customer_email"
        VARCHAR phone
        VARCHAR status "ACTIVE|INACTIVE|SUSPENDED|CLOSED"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    ACCOUNT {
        BIGINT id PK
        BIGINT customer_id FK "fk_account_customer (RESTRICT)"
        VARCHAR account_number UK "uq_account_number"
        VARCHAR account_type "CHECKING|SAVINGS|MONEY_MARKET|CERTIFICATE_OF_DEPOSIT"
        NUMERIC balance "CHECK >= 0.00"
        VARCHAR currency "default USD"
        VARCHAR status "ACTIVE|DORMANT|FROZEN|CLOSED"
        BIGINT version "Optimistic locking"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    BANK_TRANSACTION {
        BIGINT id PK
        VARCHAR transaction_reference UK "uq_transaction_reference"
        VARCHAR idempotency_key UK "uq_transaction_idempotency_key"
        BIGINT source_account_id FK "fk_transaction_source_account (RESTRICT)"
        BIGINT target_account_id FK "fk_transaction_target_account (RESTRICT)"
        VARCHAR transaction_type "DEPOSIT|WITHDRAWAL|TRANSFER"
        NUMERIC amount "CHECK > 0.00"
        VARCHAR currency "default USD"
        VARCHAR status "PENDING|SUCCESS|FAILED|REVERSED"
        VARCHAR description
        TIMESTAMPTZ created_at
        TIMESTAMPTZ completed_at
        TIMESTAMPTZ updated_at
    }

    TRANSACTION_AUDIT {
        BIGINT id PK
        BIGINT transaction_id FK "fk_audit_transaction (CASCADE)"
        BIGINT account_id FK "fk_audit_account (RESTRICT)"
        VARCHAR action_type "CREDIT|DEBIT"
        NUMERIC amount "CHECK > 0.00"
        NUMERIC balance_before "CHECK >= 0.00"
        NUMERIC balance_after "CHECK >= 0.00"
        TIMESTAMPTZ created_at
    }

    FAILED_TRANSACTION {
        BIGINT id PK
        VARCHAR transaction_reference
        BIGINT transaction_id FK "fk_failed_tx_bank_transaction (SET NULL)"
        BIGINT source_account_id FK "fk_failed_tx_source_account (SET NULL)"
        BIGINT target_account_id FK "fk_failed_tx_target_account (SET NULL)"
        VARCHAR transaction_type "DEPOSIT|WITHDRAWAL|TRANSFER"
        NUMERIC amount "CHECK > 0.00"
        VARCHAR error_code
        TEXT error_message
        TIMESTAMPTZ failed_at
    }

    APP_USER {
        BIGINT id PK
        VARCHAR email UK "uq_app_user_email"
        VARCHAR password_hash
        VARCHAR role "ADMIN|CUSTOMER"
        BIGINT customer_id FK "fk_app_user_customer & uq_app_user_customer (RESTRICT)"
        VARCHAR status "PENDING_ACTIVATION|ACTIVE|LOCKED|DISABLED"
        INTEGER failed_login_attempts
        TIMESTAMPTZ locked_until
        BIGINT token_version
        TIMESTAMPTZ last_login_at
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }

    CUSTOMER_ACTIVATION_TOKEN {
        BIGINT id PK
        BIGINT user_id FK "fk_activation_token_user (CASCADE)"
        VARCHAR token_hash UK "uq_activation_token_hash"
        TIMESTAMPTZ expires_at
        TIMESTAMPTZ used_at
        TIMESTAMPTZ revoked_at
        TIMESTAMPTZ created_at
    }

    REVOKED_JWT {
        VARCHAR jti PK
        TIMESTAMPTZ expires_at
        TIMESTAMPTZ revoked_at
    }

    CUSTOMER ||--o{ ACCOUNT : "owns"
    CUSTOMER ||--o| APP_USER : "authenticates_as"
    APP_USER ||--o{ CUSTOMER_ACTIVATION_TOKEN : "receives"
    ACCOUNT ||--o{ BANK_TRANSACTION : "source_account"
    ACCOUNT ||--o{ BANK_TRANSACTION : "target_account"
    BANK_TRANSACTION ||--o{ TRANSACTION_AUDIT : "generates"
    ACCOUNT ||--o{ TRANSACTION_AUDIT : "ledger_for"
    ACCOUNT ||--o{ FAILED_TRANSACTION : "failed_source"
    ACCOUNT ||--o{ FAILED_TRANSACTION : "failed_target"
    BANK_TRANSACTION ||--o{ FAILED_TRANSACTION : "optional_transaction_ref"
```

---

## Schema & Relationship Explanation

### Core Banking Tables (`database/schema.sql`)
- **`customer` -> `account` (One-to-Many):** Each customer can hold zero or more bank accounts (`fk_account_customer`, `ON DELETE RESTRICT`). Account balances are constrained to `balance >= 0.00` (`chk_account_balance`).
- **`account` -> `bank_transaction` (One-to-Many via `source_account_id` and `target_account_id`):**
  - `DEPOSIT`: `source_account_id IS NULL` and `target_account_id IS NOT NULL`.
  - `WITHDRAWAL`: `source_account_id IS NOT NULL` and `target_account_id IS NULL`.
  - `TRANSFER`: both `source_account_id` and `target_account_id` are non-null and `source_account_id <> target_account_id` (`chk_transaction_party_rules`).
  - Uniqueness is enforced on `transaction_reference` (`uq_transaction_reference`) and non-null `idempotency_key` (`uq_transaction_idempotency_key`).
- **`bank_transaction` & `account` -> `transaction_audit` (One-to-Many):** Immutable ledger recording `balance_before`, `balance_after`, and `action_type` (`CREDIT` or `DEBIT`) with mathematical consistency enforced by `chk_audit_math_consistency`.
- **`failed_transaction`:** Dead-letter audit table persisting rejected operations independently of primary transaction rollbacks (`ON DELETE SET NULL` on account and optional `transaction_id` references). Note that `FailedTransaction.java` does not map `transaction_id` in JPA; analytics and reporting queries deduplicate against `bank_transaction` using `transaction_reference`.

### Authentication Tables (`database/phase-8-auth-schema.sql`)
- **`customer` -> `app_user` (Optional One-to-One):** `CUSTOMER` users must reference a unique `customer_id` (`uq_app_user_customer`, `ON DELETE RESTRICT`), whereas `ADMIN` users must have `customer_id IS NULL` (`chk_app_user_role_customer`).
- **`app_user` -> `customer_activation_token` (One-to-Many):** Stores SHA-256 hashes of one-time, 24-hour customer activation tokens (`ON DELETE CASCADE`).
- **`revoked_jwt` (Standalone):** Stores revoked JWT IDs (`jti`) until their natural expiration timestamp so logged-out tokens cannot be reused.
