# Moneypólio

A personal finance REST API that helps users track their income and expenses in a simple way and better understand where their money goes.

> **Status:** in development 🚧. Phase 3 (CRUD) complete; Phase 4 (business rules) in progress: transaction filters and summaries are done, budgets are next.

> [!WARNING]
> **`X-User-Id` is temporary and insecure: any client can impersonate another user.** Until Phase 5, the API identifies the user only by the `X-User-Id` header, with no authentication. It will be removed in Phase 5, when the user id comes from a JWT token. Do not expose this API outside your machine.

## About

Moneypólio is a portfolio project built to practice professional backend development with Java and Spring Boot. Each user will be able to register income and expenses, organize them into categories, and see their balance over time.

The name blends "money" and "monopólio" (Portuguese for "monopoly"): the idea of having full control over your own money.

## Planned features

- User registration and login with JWT authentication
- Income and expense management (create, edit, delete, list)
- Custom categories for income and expenses
- Filters by period and category
- Balance and monthly summary
- Financial dashboard and reports (later)

## Tech stack

- Java 25
- Spring Boot
- PostgreSQL
- Maven
- JUnit 6 and Mockito

## How to run

### Prerequisites

- JDK 25
- PostgreSQL 18 running, with a `moneypolio` database and a `moneypolio_app` user that can access it

### 1. Configure the environment

Copy `.env.example` to `.env` in the project root and fill in your own database credentials:

```bash
cp .env.example .env
```

The `.env` file is ignored by Git. Never commit it.

### 2. Start the application

```bash
./mvnw spring-boot:run
```

On Windows PowerShell, use `.\mvnw spring-boot:run`. Flyway creates the tables on the first start, and the API listens on `http://localhost:8080`.

### 3. Create a user

There is no sign-up endpoint yet (it arrives in Phase 5), so create a user directly in the database. Run this after the first start, so the tables already exist:

```bash
psql -U moneypolio_app -d moneypolio
```

```sql
INSERT INTO users (name, email, password_hash)
VALUES ('Test User', 'test@example.com', 'not-used-yet')
RETURNING id;
```

The `password_hash` is not used before Phase 5; any placeholder works. Send the returned `id` in the `X-User-Id` header of every request:

```bash
curl -X POST http://localhost:8080/api/categories \
  -H "X-User-Id: 1" \
  -H "Content-Type: application/json" \
  -d '{"name": "Food", "type": "EXPENSE"}'
```

### 4. Run the tests

```bash
./mvnw test
```

The tests need PostgreSQL running and the `.env` file configured.

## Endpoints

Every request needs the `X-User-Id` header. Errors are returned as `ProblemDetail` (`application/problem+json`).

| Method   | URL                      | Description                    | Success |
| -------- | ------------------------ | ------------------------------ | ------- |
| `POST`   | `/api/categories`        | Create a category              | 201     |
| `GET`    | `/api/categories`        | List the user's categories     | 200     |
| `GET`    | `/api/categories/{id}`   | Get a category                 | 200     |
| `PATCH`  | `/api/categories/{id}`   | Rename a category              | 200     |
| `DELETE` | `/api/categories/{id}`   | Delete a category              | 204     |
| `POST`   | `/api/transactions`      | Create a transaction           | 201     |
| `GET`    | `/api/transactions`      | List the user's transactions, with optional filters | 200     |
| `GET`    | `/api/transactions/{id}` | Get a transaction              | 200     |
| `PUT`    | `/api/transactions/{id}` | Replace a transaction          | 200     |
| `DELETE` | `/api/transactions/{id}` | Delete a transaction           | 204     |
| `GET`    | `/api/balance`           | Get the user's balance         | 200     |
| `GET`    | `/api/summaries/by-category` | Get totals by category for a period | 200     |
| `GET`    | `/api/summaries/by-month` | Get income, expenses and net result by month | 200     |
| `GET`    | `/api/summaries/by-day`  | Get income, expenses and running balance by day | 200     |

Request and response bodies, validation rules and error codes are documented (in Portuguese) in [docs/api.md](docs/api.md).

## Author

Kaiky Pieper Rodrigues, Information Systems student

[LinkedIn](https://www.linkedin.com/in/kaiky-pieper-rodrigues-2b72a0308/)