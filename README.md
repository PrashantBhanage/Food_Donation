# Food Donation Management System

A Core Java web application that connects food donors with receivers such as NGOs, orphanages, and old-age homes.

## Technology
- Java 17+
- Built-in `com.sun.net.httpserver.HttpServer` (no web framework)
- JDBC with MySQL and `PreparedStatement`
- Maven for dependency management
- MySQL Connector/J, Gson, BCrypt (`jbcrypt`), and JUnit 5

## Repository structure
```text
Food_Donation/
├── Backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/fooddonation/
│       │   ├── controllers/
│       │   ├── middleware/
│       │   ├── services/
│       │   │   └── auth/
│       │   ├── dao/
│       │   │   └── impl/
│       │   ├── models/
│       │   │   └── enums/
│       │   ├── util/
│       │   └── Main.java
│       └── test/java/com/fooddonation/
│           ├── dao/
│           ├── integration/
│           ├── services/auth/
│           └── util/
├── db/
│   ├── schema.sql
│   └── sample_data.sql
├── Frontend/
│   └── .gitkeep
├── .gitignore
└── README.md
```

## Phase 1 — Project setup

### Requirements
- JDK 17 or newer
- Maven 3.8 or newer
- MySQL 8.0.16 or newer

### Backend configuration
The application reads these environment variables:

| Variable | Default |
|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/food_donation?useSSL=false&serverTimezone=UTC` |
| `DB_USERNAME` | `root` |
| `DB_PASSWORD` | empty |
| `PORT` | `8080` |

Set your database credentials in your shell; do not commit them.

### Build
From the repository root:
```bash
cd Backend
mvn clean test
```

### Run
```bash
mvn package
mvn dependency:copy-dependencies
java -cp "target/classes:target/dependency/*" com.fooddonation.Main
```

### Health check
```bash
curl -i http://localhost:8080/api/health
```
Expected response:
```http
HTTP/1.1 200 OK
Content-Type: application/json; charset=UTF-8

{"status":"UP","service":"food-donation-backend"}
```
Only `GET` is supported by the health endpoint. Other methods return HTTP `405 Method Not Allowed`.

## Phase 2 — MySQL database

### Create the database and tables
Run these commands from the repository root. The MySQL user must have permission to create a database and tables.

```bash
mysql -u root -p < db/schema.sql
mysql -u root -p < db/sample_data.sql
```

The schema creates the `food_donation` database and these five tables:
- `users` — donor, receiver, and admin accounts
- `food_donations` — food details, preparation/expiry times, location, and status
- `donation_requests` — receiver requests and their status
- `categories` — the supported `Veg` and `Non-veg` values
- `feedback` — user feedback and a 1–5 rating

Foreign keys preserve related records. Unique constraints prevent duplicate email addresses and repeated requests from the same receiver for the same donation. Check constraints reject non-positive quantities, invalid preparation/expiry order, and ratings outside 1–5.

### Verify the database
```bash
mysql -u root -p -D food_donation -e "SHOW TABLES;"
mysql -u root -p -D food_donation -e "SELECT category_id, category_name FROM categories;"
mysql -u root -p -D food_donation -e "SELECT user_id, name, email, role, is_blocked FROM users WHERE role = 'ADMIN';"
```

### Local development admin seed
The sample data script creates this administrator only when the email does not already exist:

| Field | Value |
|---|---|
| Email | `admin@fooddonation.local` |
| Password | `FoodAdmin@2026` |
| Role | `ADMIN` |

The database stores a BCrypt hash, not the plaintext password. This is a development-only account; change this password before using the database outside a local environment. The login endpoint is implemented in Phase 5.

### Database design notes
- Donation quantity is stored as a positive `DECIMAL(10,2)` value.
- Food category values are constrained through a foreign key to `categories`.
- `prepared_time` and `expiry_time` are stored as `DATETIME`; the backend must consistently write and interpret them in UTC.
- Expiry cannot be enforced with a table CHECK against the current time. Availability queries and the expiry-handling phase must exclude records where `expiry_time <= UTC_TIMESTAMP()` and mark them expired as appropriate.
- Donor/receiver role ownership is enforced by backend authorization in later phases; foreign keys alone only guarantee that the referenced user exists.

## Phase 3 — Java models and DAO interfaces

The model package contains one plain Java class for each database entity: `User`, `FoodDonation`, `DonationRequest`, `Category`, and `Feedback`. Enums in `models.enums` match the role and status values stored by MySQL.

DAO interfaces define persistence operations for users, donations, requests, categories, and feedback. They are implemented in Phase 4.

## Phase 4 — JDBC connectivity and DAO implementations

### Database connection
`DatabaseConnection.getConnection()` obtains a JDBC connection using `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. The MySQL Connector/J Maven dependency supplies the JDBC driver.

### DAO implementations
The `dao.impl` package contains `UserDaoImpl`, `FoodDonationDaoImpl`, `DonationRequestDaoImpl`, `CategoryDaoImpl`, and `FeedbackDaoImpl`. Every SQL operation uses `PreparedStatement`; query values are bound as parameters. Result sets and prepared statements are closed with try-with-resources.

DAO methods do not close or commit the caller-owned `Connection`. A service can use one connection for multiple DAO calls and decide when to commit or roll back a transaction. This is required for multi-table operations such as accepting a request and updating donation/request statuses together.

Available-food DAO queries require `status = 'AVAILABLE'` and `expiry_time > asOf`, so expired food is not returned even if its stored status has not yet been changed to `EXPIRED`. `markExpired` can update expired AVAILABLE or REQUESTED donations; the expiry-handling service will call it in a later phase.

### Unit tests
The DAO unit tests use lightweight JDBC proxies, so they do not need a running MySQL server:
```bash
cd Backend
mvn test
```
The tests verify that email input is bound through a `PreparedStatement`, user rows map to Java models, and available-food queries exclude expired records.

### Optional MySQL integration test
First run the Phase 2 schema and sample-data scripts. Then enable the integration test:
```bash
cd Backend
RUN_DB_INTEGRATION_TESTS=true mvn test
```
The integration test reads the seeded administrator and the two food categories. It is disabled unless `RUN_DB_INTEGRATION_TESTS=true` is set.


## Phase 5 — Authentication and authorization

### Registration
Public registration is available for donors and receivers only. It does not accept ADMIN as a public role. The seeded administrator can log in, but administrator accounts must be provisioned by an administrator through a trusted database/setup process.

### Register a donor
```bash
curl -i -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name":"Asha Donor","email":"asha@example.com","password":"StrongPassword!2026","phone":"9876543210","address":"Pune","role":"DONOR"}'
```

### Register a receiver
```bash
curl -i -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"name":"City NGO","email":"ngo@example.com","password":"StrongPassword!2026","phone":"9876543211","address":"Pune","role":"RECEIVER"}'
```

### Login
```bash
curl -i -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"asha@example.com","password":"StrongPassword!2026"}'
```

A successful register or login response includes an opaque bearer token, its type, its lifetime in seconds, and a safe user profile. The profile deliberately excludes the password hash.

### Read the current authenticated account
Replace `<ACCESS_TOKEN>` with the token returned by registration or login:
```bash
curl -i http://localhost:8080/api/auth/me \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

### Logout
```bash
curl -i -X POST http://localhost:8080/api/auth/logout \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

### Authentication rules
- Passwords are hashed and verified with BCrypt using work factor 12.
- Passwords must contain at least 8 characters and no more than 72 UTF-8 bytes (the BCrypt input limit).
- Email addresses are trimmed and normalized to lowercase before storage/lookups.
- Public registration accepts only `DONOR` or `RECEIVER`; `ADMIN` registration is rejected.
- The login endpoint rejects invalid passwords and blocked accounts.
- Protected routes require `Authorization: Bearer <token>`. Middleware checks token validity/expiry, reloads the account from MySQL on every protected request, rejects blocked users, and checks the route's allowed roles.
- `/api/auth/me` and `/api/auth/logout` currently allow all three authenticated roles.
- Authentication tokens contain 256 bits of random data and expire after 8 hours. The current token store is in-memory; tokens are invalidated when the server restarts and are intended for this single-process learning project. A multi-instance deployment would need a shared/persistent session store.
- Request JSON bodies are limited to 16 KB. Missing JSON content type, malformed JSON, missing values, invalid email/phone, and invalid role values are rejected by the backend.

### Common authentication responses
| HTTP status | Meaning |
|---|---|
| `200` | Login, profile, or logout succeeded |
| `201` | Account registered |
| `400` | Invalid request or input |
| `401` | Missing, invalid, or expired token; invalid login |
| `403` | Blocked account or insufficient role |
| `409` | Email already registered |
| `503` | Database/authentication service unavailable |

### Phase 5 tests
Run unit tests (including token expiry/revocation, registration validation, and BCrypt password verification):
```bash
cd Backend
mvn test
```

To enable the database integration tests, first run the Phase 2 schema and sample data scripts, configure `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`, then run:
```bash
RUN_DB_INTEGRATION_TESTS=true mvn test
```

## Implementation status
- [x] Step 0: repository skeleton and project files
- [x] Phase 1: Maven configuration, environment-based DB settings, Core Java HTTP server, health endpoint
- [x] Phase 2: MySQL schema, reference categories, and BCrypt admin seed
- [x] Phase 3: Java model classes, enums, and DAO interfaces
- [x] Phase 4: JDBC connection helper, DAO implementations, unit tests, and opt-in integration test
- [x] Phase 5: registration, login, BCrypt verification, bearer tokens, blocked-user checks, and role middleware
- [x] Phase 6: donor workflows and transactional request decisions
- [ ] Phase 7 onward: application features

The frontend intentionally contains only `.gitkeep` until the final frontend phase.

## Phase 6 — Donor module

All donor routes are mounted beneath `/api/donor` and require a valid Bearer token for a user whose current role is `DONOR`.

### Endpoints

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/donor/donations` | Create a donation |
| GET | `/api/donor/donations` | List the authenticated donor's donations |
| GET | `/api/donor/donations/{donationId}/requests` | View requests for an owned donation |
| POST | `/api/donor/requests/{requestId}/accept` | Accept a pending request |
| POST | `/api/donor/requests/{requestId}/reject` | Reject a pending request |
| GET | `/api/donor/history` | List completed and expired donations |

### Create donation example

```http
POST /api/donor/donations
Authorization: Bearer <access-token>
Content-Type: application/json
```

```json
{
  "foodName": "Vegetable Pulao",
  "foodCategory": "Veg",
  "quantity": 12.50,
  "preparedTime": "2026-12-02T10:30:00",
  "expiryTime": "2026-12-02T15:00:00",
  "location": "Pune, Camp"
}
```

Preparation and expiry values use ISO local date-time strings. Preparation time cannot be in the future. Expiry must be after preparation and must still be in the future when the donation is created. Quantity must be positive and fit `DECIMAL(10,2)`.

### Request decisions and transactions

Accept and reject operations run inside a JDBC transaction on one connection. The service locks the donation row using `SELECT ... FOR UPDATE`, confirms donor ownership, rechecks the pending request, and then updates all related statuses before committing.

When accepting a request:
1. The selected request becomes `ACCEPTED`.
2. Other pending requests for the donation become `REJECTED`.
3. The donation becomes `COMPLETED`.

When rejecting a request, the donation stays `REQUESTED` while other pending requests remain. When the last pending request is rejected, the donation returns to `AVAILABLE`.

If the deadline has passed when a donor decides a request, the service marks the donation `EXPIRED`, rejects all pending requests, commits those safety updates, and returns HTTP `409 Conflict`.

### Donor API response codes

- `201 Created` — donation created.
- `200 OK` — listing or request decision completed.
- `400 Bad Request` — invalid input or date/quantity validation failure.
- `401 Unauthorized` — missing or invalid authentication.
- `403 Forbidden` — wrong role or donation owned by another donor.
- `404 Not Found` — donation or request does not exist.
- `409 Conflict` — request already processed, donation not awaiting requests, or donation deadline elapsed.
- `503 Service Unavailable` — database operation failed.

