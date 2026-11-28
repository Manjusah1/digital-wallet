# Digital Wallet API

A REST API for a simple digital wallet, built with **Spring Boot**. You can open accounts,
deposit, withdraw, transfer money between accounts and see a paged statement. A small
HTML/JavaScript page is included to demo the API in the browser.

The focus is on getting money movement right: every transfer is **all-or-nothing**, and
two requests hitting the same account at the same moment can never corrupt its balance.

![Digital Wallet demo page](docs/screenshot.png)

Sending money from the **Transfer** tab:

![Transfer tab in the demo page](docs/transfer.png)

## Architecture

**A classic layered Spring Boot app: each layer only talks to the one below it.**

```mermaid
flowchart TD
    subgraph Clients
        UI["Demo page<br/>index.html + app.js"]
        SW["Swagger UI"]
        CL["curl / Postman"]
    end

    subgraph App["Spring Boot app (port 8080)"]
        direction TB
        C["Controllers<br/>AccountController, TransferController<br/>@Valid request DTOs"]
        EH["GlobalExceptionHandler<br/>exceptions to problem-detail JSON"]
        S["WalletService<br/>@Transactional, row locks, business rules"]
        R["Repositories (Spring Data JPA)<br/>AccountRepository, WalletTransactionRepository"]
    end

    DB[("Database<br/>H2 in-memory (default)<br/>or MySQL 8 (profile mysql)")]

    UI -->|JSON over HTTP| C
    SW -->|JSON over HTTP| C
    CL -->|JSON over HTTP| C
    C --> S
    S --> R
    R -->|Hibernate SQL| DB
    C -. errors .-> EH
    S -. throws .-> EH
```

| Layer | Job | Knows nothing about |
|---|---|---|
| Controller | HTTP: URLs, status codes, validating input | SQL, locking |
| Service | Business rules: balance checks, transactions, locks | HTTP |
| Repository | Reading and writing rows | Business rules |
| Exception handler | One place that turns errors into JSON | Where the error came from |

**Data model:** one account has many statement rows.

```mermaid
erDiagram
    ACCOUNTS ||--o{ WALLET_TRANSACTIONS : "has"
    ACCOUNTS {
        bigint id PK
        varchar account_number UK "WAL + 9 digits"
        varchar holder_name
        varchar email UK
        decimal balance "15,2"
        bigint version "optimistic lock"
        timestamp created_at
    }
    WALLET_TRANSACTIONS {
        bigint id PK
        bigint account_id FK
        varchar type "DEPOSIT, WITHDRAWAL, TRANSFER_IN, TRANSFER_OUT"
        decimal amount
        decimal balance_after
        varchar counterparty "other account in a transfer"
        varchar reference "same for both sides of a transfer"
        varchar description
        timestamp created_at
    }
```

## Tech stack

| Area | Used |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 4, Spring Web MVC, Spring Data JPA (Hibernate), Bean Validation |
| Database | H2 (in-memory, default) or MySQL 8 (profile `mysql`, via Docker Compose) |
| API docs | springdoc-openapi (Swagger UI) |
| Tests | JUnit 6 (Jupiter), AssertJ, MockMvc |
| Frontend | Plain HTML, CSS and JavaScript (`fetch`), served by the same app |
| Build | Maven (wrapper included, no install needed) |

## Run it

You only need **JDK 17 or newer**.

```bash
./mvnw spring-boot:run
```

Then open:

| URL | What it is |
|---|---|
| http://localhost:8080 | Demo page |
| http://localhost:8080/swagger-ui.html | Swagger UI: try every endpoint |
| http://localhost:8080/h2-console | H2 console (JDBC URL `jdbc:h2:mem:walletdb`, user `sa`, no password) |

Three demo accounts are created on startup. H2 lives in memory, so data resets on restart.

### Run with MySQL (data persists)

```bash
docker compose up -d                                   # MySQL 8.4 on port 3307
./mvnw spring-boot:run -Dspring-boot.run.profiles=mysql
docker compose down                                    # stop it later (data is kept in a volume)
```

Connection settings can be overridden with `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` and
`DB_PASSWORD`.

### Run the tests

```bash
./mvnw test
```

## API

| Method | Endpoint | Does | Success |
|---|---|---|---|
| POST | `/api/accounts` | Open an account (optional opening deposit) | 201 + `Location` |
| GET | `/api/accounts` | List all accounts | 200 |
| GET | `/api/accounts/{accountNumber}` | Get one account | 200 |
| POST | `/api/accounts/{accountNumber}/deposit` | Add money | 200 |
| POST | `/api/accounts/{accountNumber}/withdraw` | Take money out | 200 |
| POST | `/api/transfers` | Move money between two accounts | 201 |
| GET | `/api/accounts/{accountNumber}/transactions?page=0&size=10` | Statement, newest first | 200 |

**Example: a transfer** *(illustrative account numbers and amounts)*

```bash
curl -X POST localhost:8080/api/transfers \
  -H "Content-Type: application/json" \
  -d '{"fromAccount":"WAL100000001","toAccount":"WAL100000002","amount":200,"description":"Rent"}'
```

```json
{
  "reference": "3f1c9a52-...",
  "fromAccount": "WAL100000001",
  "toAccount": "WAL100000002",
  "amount": 200.00,
  "fromBalanceAfter": 300.00,
  "toBalanceAfter": 300.00,
  "completedAt": "2026-11-28T10:15:00"
}
```

### Errors

Errors use the standard **problem detail** JSON format (RFC 9457), so every error has the same shape:

```json
{ "status": 422, "title": "Insufficient balance",
  "detail": "Insufficient balance in WAL100000001: available 300.00, requested 900.00" }
```

| Status | When |
|---|---|
| 400 | Validation failed (an `errors` map lists each bad field), bad JSON, more than 2 decimals |
| 404 | Account not found |
| 409 | Email already registered, or a concurrent update was detected |
| 422 | Insufficient balance, or a transfer to the same account |

Rules: an amount must be between 0.01 and 1,00,000 with at most 2 decimal places; email is
unique (case-insensitive).

## How a transfer stays correct

**In short: one database transaction plus row locks taken in a fixed order.**

```mermaid
sequenceDiagram
    autonumber
    actor U as Client
    participant C as TransferController
    participant S as WalletService
    participant A as AccountRepository
    participant T as WalletTransactionRepository
    participant DB as Database

    U->>C: POST /api/transfers {from, to, amount}
    C->>C: @Valid checks the request body
    C->>S: transfer(request)
    Note over S,DB: @Transactional: BEGIN
    S->>A: lock smaller account number first
    A->>DB: SELECT ... FOR UPDATE
    S->>A: lock the other account
    A->>DB: SELECT ... FOR UPDATE
    alt balance too low
        S-->>C: InsufficientBalanceException
        Note over S,DB: ROLLBACK: nothing changes
        C-->>U: 422 problem-detail JSON
    else enough balance
        S->>S: debit sender, credit receiver
        S->>T: save TRANSFER_OUT and TRANSFER_IN rows
        Note over S,DB: COMMIT: balances and rows saved together
        S-->>C: TransferResponse
        C-->>U: 201 Created
    end
```

| Step | What happens | Why |
|---|---|---|
| 1 | `@Transactional` starts one DB transaction | Everything below is saved together or not at all |
| 2 | Lock both account rows with `SELECT ... FOR UPDATE`, **smaller account number first** | Other requests on these accounts wait; the fixed order prevents deadlock |
| 3 | Check the sender's balance | Done after locking, so the number cannot change underneath |
| 4 | Debit sender, credit receiver | `BigDecimal`, never `double`, so no rounding errors |
| 5 | Write two statement rows with the same `reference` | Full audit trail: `TRANSFER_OUT` and `TRANSFER_IN` |
| 6 | Commit, or roll back on any exception | A failed check leaves both balances untouched |

**Why the lock matters** *(illustrative)*: two withdrawals of ₹10 arrive together on an account holding ₹10.

```
Without a lock                          With a row lock
T1 reads balance = 10                   T1 locks row, reads 10
T2 reads balance = 10                   T2 waits ...
T1 writes 10 - 10 = 0                   T1 writes 0, commits, unlocks
T2 writes 10 - 10 = 0                   T2 reads 0 → "Insufficient balance"
  ↑ ₹20 paid out of ₹10                   ↑ correct
```

**Why a fixed lock order** *(illustrative)*: if request X sends A→B and request Y sends B→A,
and each locks its own sender first, X holds A and waits for B while Y holds B and waits for A,
so neither ever finishes. Locking the smaller account number first makes both wait on the
same row instead.

**Second safety net:** `Account` also has a `@Version` column (optimistic locking). If any
code path ever updated an account without the row lock, Hibernate would reject the stale
write instead of saving a wrong balance.

## Design notes

| Decision | Reason |
|---|---|
| Index on `(account_id, created_at)` | The statement query filters by account and sorts by time, so this index serves it directly |
| Statement rows are append-only | Balances can always be checked against history |
| DTOs (Java records) instead of entities in the API | The API shape stays stable when the database changes |
| `open-in-view` turned off | Database work stays inside the service layer |
| Paged history, page size capped at 50 | A large account cannot return an unbounded response |

## Tests

| Test class | What it proves |
|---|---|
| `WalletServiceTest` | Balances update correctly, a failed transfer rolls back both sides, history is newest-first and paged, email is unique |
| `WalletApiTest` | HTTP status codes, `Location` header, validation and error JSON |
| `ConcurrencyTest` | 100 parallel ₹10 withdrawals from ₹500: exactly 50 succeed and the balance ends at 0. 100 opposing A↔B transfers: no deadlock and total money is unchanged |

The concurrency tests pass on both H2 and MySQL.

## Project structure

```
src/main/java/com/manjusah/wallet
├── controller/   REST endpoints (AccountController, TransferController)
├── service/      WalletService: all money movement, transactions and locking
├── repository/   Spring Data JPA repositories (incl. the locking query)
├── entity/       Account, WalletTransaction, TransactionType
├── dto/          Request/response records with validation rules
├── exception/    Custom exceptions + GlobalExceptionHandler
└── config/       Swagger setup, demo data loader
src/main/resources
├── static/       Demo page (index.html, app.js, style.css)
├── application.properties         H2 (default)
└── application-mysql.properties   MySQL profile
```
