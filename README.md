# Banking Transaction Processing System

A full-stack banking application built using **Java 25, Spring Boot, PostgreSQL, React, and Material UI**.

The system allows customers to manage their bank accounts and perform deposits, withdrawals, and money transfers. It also provides an Admin Dashboard to manage customers, accounts, transactions, and reports.


## Table of Contents

1. Project Overview
2. Key Features
3. Technology Stack
4. Project Structure
5. Prerequisites
6. Database Setup
7. Backend Setup
8. Frontend Setup
9. API Overview
10. Testing
11. Performance Benchmark
12. Documentation and Evidence
13. Project Status

---

## 1. Project Overview

### What is this project?

The Banking Transaction Processing System is designed to simulate how a banking application works.

Customers can log in, view their accounts, check transaction history, deposit money, withdraw money, and transfer money between accounts.

Administrators can manage customers, accounts, transactions, and view reports through an Admin Dashboard.

### Main Objectives

The main goals of this project are:

- Process multiple banking transactions safely, even when several requests arrive at the same time.
- Prevent account balances from becoming negative because of concurrent withdrawals.
- Prevent the same transaction from being processed more than once.
- Make sure money transfers update both accounts correctly.
- Maintain records of successful and failed transactions.
- Protect customer information using JWT authentication and access control.
- Generate reports to understand transaction activity and system performance.

### What makes this project interesting?

This project is not only about creating basic banking operations. It also focuses on important backend concepts such as:

- Multithreading and concurrent processing.
- Database transactions and rollback.
- Pessimistic locking.
- Idempotency and duplicate request prevention.
- Exception handling and failure auditing.
- SQL query optimization and performance testing.

---

## 2. Key Features

### Customer Features

- Customer login using JWT authentication.
- View personal profile and bank accounts.
- View account balance and transaction history.
- Deposit money into an account.
- Withdraw money from an account.
- Transfer money between accounts.
- View transaction details.

### Admin Features

- Admin login and authentication.
- Register, search, and manage customers.
- Create and manage bank accounts.
- Activate, freeze, or close accounts.
- View and manage banking transactions.
- View dashboard statistics.
- Generate transaction reports.
- View failed transaction information.

### Transaction Processing

- Supports deposits, withdrawals, and transfers.
- Uses database transactions to maintain data consistency.
- Uses pessimistic locking to prevent conflicting updates.
- Uses idempotency keys to prevent duplicate transactions.
- Records successful transactions and their audit entries.
- Stores confirmed transaction failures with their reasons.
- Uses a bounded thread pool to process concurrent requests.

### Authentication and Security

- JWT-based authentication for customers and administrators.
- BCrypt password hashing.
- Customer-specific data access restrictions.
- Account lockout after repeated failed login attempts.
- JWT revocation during logout.
- Customer account activation through email.

---

## 3. Technology Stack

| Layer | Technologies |
|---|---|
| Backend | Java 25, Spring Boot 3.4.5 |
| Security | Spring Security, JWT, BCrypt |
| Backend Data Access | Spring Data JPA, Hibernate, JDBC |
| Database | PostgreSQL |
| Connection Pool | HikariCP |
| Email | Spring Mail |
| API Documentation | OpenAPI 3 / Swagger UI (springdoc-openapi) |
| Frontend | React 19, Vite |
| UI | Material UI |
| API Communication | Axios |
| Routing | React Router |
| Backend Testing | JUnit 5, Mockito, MockMvc |
| Build Tool | Maven Wrapper |
| Frontend Quality | ESLint |

---

## 4. Project Structure

```text
Banking Transaction Processing System/
│
├── backend/
│   ├── src/
│   ├── pom.xml
│   ├── mvnw
│   └── mvnw.cmd
│
├── frontend/
│   ├── src/
│   ├── package.json
│   └── .env.example
│
├── database/
│   ├── schema.sql
│   ├── phase-8-auth-schema.sql
│   ├── seed-data.sql
│   └── reports.sql
│
├── docs/
│   ├── architecture.md
│   ├── er-diagram.md
│   ├── database/database-documentation.md
│   ├── design/design-document.md
│   └── performance/performance-benchmark.md
│
├── evidence/
│   ├── phase-5/
│   ├── performance-benchmark/
│   ├── phase-7-idempotency-audit-security/
│   ├── full-stack-development-plan/
│   └── sample-structured-logs.json
│
└── README.md
```

**Folder explanation:**

- `backend/` contains the Spring Boot application and backend tests.
- `frontend/` contains the React application.
- `database/` contains SQL scripts for creating tables, inserting sample data, and generating reports.
- `docs/` contains the system architecture diagram, ER diagram, technical design document, database documentation, and performance benchmark documentation.
- `evidence/` contains test results, performance measurements, structured log samples, and database analysis.

---

## 5. Prerequisites

Before running the project, install:

- **Java JDK 25**
- **PostgreSQL 14 or later**
- **Node.js and npm**
- **Git**
- **Mailpit (optional)** for testing email functionality locally.

The project includes Maven Wrapper, so a separate Maven installation is not required.

---

## 6. Database Setup

### Step 1: Create the database

Open PostgreSQL or pgAdmin and execute:

```sql
CREATE DATABASE banking_db;
```

### Step 2: Run the SQL files

Execute these files in the following order:

1. `database/schema.sql` – Creates the main banking tables, constraints, and indexes.
2. `database/phase-8-auth-schema.sql` – Creates authentication-related tables.
3. `database/seed-data.sql` – Inserts sample customers, accounts, and transactions.
4. `database/reports.sql` – Contains SQL queries used for banking reports.

The authentication schema is executed after the main schema because it references the customer table.

**Important:** The core schema script contains table creation and cleanup operations. Review it before running it against any database containing data you want to keep.

---

## 7. Backend Setup

### Step 1: Configure environment variables

The backend requires database credentials and a JWT signing secret.

The main configuration is available in:

`backend/src/main/resources/application.properties`

Set the following variables in Windows PowerShell:

```powershell
$env:DB_PASSWORD = '<your-postgres-password>'
$env:JWT_SECRET = '<your-base64-256bit-secret>'
$env:ADMIN_BOOTSTRAP_EMAIL = 'admin@example.com'
$env:ADMIN_BOOTSTRAP_PASSWORD = '<your-admin-password>'
```

Other available settings include:

| Variable | Purpose |
|---|---|
| `DB_URL` | PostgreSQL connection URL |
| `DB_USERNAME` | PostgreSQL username |
| `ADMIN_BOOTSTRAP_EMAIL` | Initial administrator email |
| `ADMIN_BOOTSTRAP_PASSWORD` | Initial administrator password |
| `MAIL_HOST` | SMTP server address |
| `MAIL_PORT` | SMTP server port |
| `MAIL_USERNAME` | SMTP username |
| `MAIL_PASSWORD` | SMTP password |
| `APP_FRONTEND_BASE_URL` | Frontend URL used in activation links |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend origins |

The database URL defaults to:

`jdbc:postgresql://localhost:5432/banking_db`

Never upload actual passwords, JWT secrets, or other credentials to GitHub.

### Step 2: Start the backend

Open PowerShell in the project root and execute:

```powershell
.\backend\mvnw.cmd -f backend\pom.xml spring-boot:run
```

The backend will start at:

`http://localhost:8080`

Health endpoint:

`http://localhost:8080/api/health`

---

## 8. Frontend Setup

### Step 1: Configure the frontend

The frontend uses `VITE_API_BASE_URL` to connect to the backend.

The example configuration is available in:

`frontend/.env.example`

Example:

```env
VITE_API_BASE_URL=http://localhost:8080
```

If needed, copy this file to `frontend/.env` and update the backend URL.

### Step 2: Install dependencies

Run this command from the project root:

```powershell
npm --prefix frontend install
```

### Step 3: Start the frontend

```powershell
npm --prefix frontend run dev
```

The frontend will be available at:

`http://localhost:5173`

### Step 4: Check the frontend build

Run ESLint:

```powershell
npm --prefix frontend run lint
```

Create a production build:

```powershell
npm --prefix frontend run build
```

---

## 9. API Overview

The backend exposes REST APIs for the following operations:

| API | Purpose |
|---|---|
| `/api/auth/**` | Customer and Admin authentication |
| `/api/customers/**` | Customer management |
| `/api/accounts/**` | Bank account management |
| `/api/transactions/**` | Deposits, withdrawals, transfers, and transaction history |
| `/api/admin/**` | Admin dashboard, management, and reports |
| `/api/health` | Backend health check |

Some important transaction endpoints:

```http
POST /api/transactions/deposit
POST /api/transactions/withdraw
POST /api/transactions/transfer
GET  /api/transactions
```

Transaction requests can include an `Idempotency-Key` header to prevent duplicate processing when a request is retried.

### Interactive API Documentation (Swagger UI)

When running the backend locally (non-`prod` profile), interactive OpenAPI 3 documentation is available at:

- **Swagger UI:** `http://localhost:8080/swagger-ui/index.html`
- **OpenAPI JSON Spec:** `http://localhost:8080/v3/api-docs`

To test protected endpoints in Swagger UI, obtain an `accessToken` from `POST /api/auth/admin/login` or `POST /api/auth/customer/login` and paste it into the **Authorize** (`bearerAuth`) dialog. Swagger UI and `/v3/api-docs` are disabled when `SPRING_PROFILES_ACTIVE=prod`.

---

## 10. Testing

### Backend Tests

Run the standard Maven test suite:

```powershell
.\backend\mvnw.cmd -f backend\pom.xml clean test
```

PostgreSQL integration tests require a configured database and `DB_PASSWORD`.

For example:

```powershell
$env:DB_PASSWORD = '<your-postgres-password>'
.\backend\mvnw.cmd -f backend\pom.xml clean test
```

### Frontend Tests and Build Checks

Run:

```powershell
npm --prefix frontend run lint
npm --prefix frontend run build
```

### Performance Benchmark

The performance benchmark is separate from the normal test suite.

It processes 50,000 transactions with different worker-thread configurations.

Run it using:

```powershell
$env:DB_PASSWORD = '<your-postgres-password>'

.\backend\mvnw.cmd -f backend\pom.xml test -Dtest=TransactionBenchmarkRunnerTest -DrunBenchmark=true
```

This benchmark should be run separately because it uses a dedicated database workload.

---

## 11. Performance Benchmark

The system was tested using **50,000 transactions** with different numbers of worker threads.

### Recorded Results

| Worker Threads | Transactions | Successful | Failed | Throughput |
|---:|---:|---:|---:|---:|
| 1 | 50,000 | 50,000 | 0 | 404.69 TPS |
| 5 | 50,000 | 50,000 | 0 | 1,753.94 TPS |
| 10 | 50,000 | 50,000 | 0 | 2,163.25 TPS |
| 20 | 50,000 | 50,000 | 0 | 1,958.25 TPS |

TPS means Transactions Per Second.

### What do these results tell us?

- With one worker, the system processed approximately 405 transactions per second.
- Increasing the workers to five significantly improved performance.
- Performance reached its highest recorded throughput with ten workers.
- Increasing the workers to twenty did not improve performance. Throughput actually decreased.

### Why did performance decrease with 20 workers?

The database connection pool has a maximum size of 10 connections.

When 20 workers were used, only 10 could actively use database connections at a time. The remaining workers had to wait.

This created additional waiting and resource contention, reducing overall throughput.

**Conclusion:** Adding more threads does not always improve performance. The database connection pool and database workload also affect the result.

Detailed reports:

- [Benchmark Comparison](evidence/performance-benchmark/benchmark-comparison.md)
- [Bottleneck Analysis](evidence/performance-benchmark/bottleneck-analysis.md)
- [Benchmark Results CSV](evidence/performance-benchmark/benchmark-results.csv)

---

## 12. Documentation and Evidence

### Technical Documentation

| Document | Link |
|---|---|
| Architecture Diagram | [docs/architecture.md](docs/architecture.md) |
| ER Diagram | [docs/er-diagram.md](docs/er-diagram.md) |
| Technical Design Document | [docs/design/design-document.md](docs/design/design-document.md) |
| Database Documentation | [docs/database/database-documentation.md](docs/database/database-documentation.md) |
| Performance Benchmark | [docs/performance/performance-benchmark.md](docs/performance/performance-benchmark.md) |

### Testing and Verification Evidence

The repository includes evidence of testing and development:

| Documentation | Location |
|---|---|
| Database analysis and query performance | `evidence/full-stack-development-plan/database-analysis.md` |
| Concurrency test records | `evidence/phase-5/5.5-concurrency/5.5.2-multithreaded-tests/test-record.md` |
| Failed transaction tests | `evidence/phase-7-idempotency-audit-security/7.4-failed-transaction-recording/test-record.md` |
| Concurrent idempotency tests | `evidence/phase-7-idempotency-audit-security/7.6-integration-concurrency-tests/test-record.md` |
| Performance benchmark | `evidence/performance-benchmark/` |
| Sample structured JSON logs | `evidence/sample-structured-logs.json` |

---

## 13. Project Status

The main banking application features have been implemented, including:

- Customer and Admin authentication.
- Customer and account management.
- Deposits, withdrawals, and money transfers.
- Concurrent transaction processing.
- Pessimistic database locking.
- Idempotency and duplicate transaction prevention.
- Failed transaction recording.
- Admin transaction management.
- Admin dashboard and SQL reports.

The project also includes backend tests, PostgreSQL integration tests, frontend build checks, and a 50,000-transaction performance benchmark.

This project was developed to demonstrate full-stack development, Java backend engineering, database consistency, concurrency handling, and performance analysis.
