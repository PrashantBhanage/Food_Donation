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
│           ├── controllers/
│           ├── dao/
│           ├── integration/
│           ├── services/auth/
│           └── util/
├── db/
│   ├── schema.sql
│   └── sample_data.sql
├── Frontend/
│   ├── index.html
│   ├── app.js
│   ├── styles.css
│   └── favicon.svg
├── scripts/
│   └── smoke-test.sh
├── .github/workflows/ci.yml
├── .dockerignore
├── .env.example
├── Dockerfile
├── docker-compose.yml
├── Deployment.md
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
java -Duser.timezone=UTC -cp "target/classes:target/dependency/*" com.fooddonation.Main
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
- Donor and receiver roles are enforced by authentication middleware, and each workflow checks ownership using the authenticated user ID; foreign keys alone only guarantee that the referenced user exists.

## Phase 3 — Java models and DAO interfaces

The model package contains one plain Java class for each database entity: `User`, `FoodDonation`, `DonationRequest`, `Category`, and `Feedback`. Enums in `models.enums` match the role and status values stored by MySQL.

DAO interfaces define persistence operations for users, donations, requests, categories, and feedback. They are implemented in Phase 4.

## Phase 4 — JDBC connectivity and DAO implementations

### Database connection
`DatabaseConnection.getConnection()` obtains a JDBC connection using `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. The MySQL Connector/J Maven dependency supplies the JDBC driver.

### DAO implementations
The `dao.impl` package contains `UserDaoImpl`, `FoodDonationDaoImpl`, `DonationRequestDaoImpl`, `CategoryDaoImpl`, and `FeedbackDaoImpl`. Every SQL operation uses `PreparedStatement`; query values are bound as parameters. Result sets and prepared statements are closed with try-with-resources.

DAO methods do not close or commit the caller-owned `Connection`. A service can use one connection for multiple DAO calls and decide when to commit or roll back a transaction. This is required for multi-table operations such as accepting a request and updating donation/request statuses together.

Receiver discovery queries require `expiry_time > asOf` and include both `AVAILABLE` and `REQUESTED` donations. A `REQUESTED` donation remains open to other receivers until a donor accepts one request. Expired food is excluded even if its stored status has not yet been changed to `EXPIRED`. `markExpired` can update expired AVAILABLE or REQUESTED donations.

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

## Phase 7 — Receiver module

All receiver endpoints require a valid Bearer token and an authenticated account whose role is RECEIVER. Receiver identity comes from the token-backed user profile; the request body cannot choose a receiver ID.

### Endpoints

| Method | Endpoint | Description |
|---|---|---|
| GET | /api/receiver/donations | List unexpired donations open for requests |
| GET | /api/receiver/donations/search?location=Pune | Search by pickup-location substring |
| POST | /api/receiver/requests | Request a donation |
| GET | /api/receiver/requests | List the authenticated receiver's requests |
| GET | /api/receiver/requests/{requestId} | Read one of the receiver's requests |

### Browse and search

    curl -i http://localhost:8080/api/receiver/donations \
      -H "Authorization: Bearer <RECEIVER_ACCESS_TOKEN>"

    curl -i "http://localhost:8080/api/receiver/donations/search?location=Pune%20Camp" \
      -H "Authorization: Bearer <RECEIVER_ACCESS_TOKEN>"

Discovery excludes donations whose safe-collection deadline has passed. It includes both AVAILABLE and REQUESTED records: an existing pending request does not prevent another receiver from submitting a competing request before the donor makes a decision.

### Submit a donation request

    curl -i -X POST http://localhost:8080/api/receiver/requests \
      -H "Authorization: Bearer <RECEIVER_ACCESS_TOKEN>" \
      -H "Content-Type: application/json" \
      -d '{"donationId":10}'

The service locks the donation row with SELECT ... FOR UPDATE, checks that the donation is still unexpired and open, and checks for a previous request from this receiver. It creates a PENDING request and changes an AVAILABLE donation to REQUESTED in the same transaction. Other receivers can still request a REQUESTED donation. The database unique key and row lock protect against duplicate concurrent submissions. A receiver may submit only one request for a donation; a previous rejected request cannot be resubmitted.

If a request arrives after the safe-collection deadline, the service marks the donation EXPIRED, rejects any remaining pending requests, commits those updates, and returns 409 Conflict. Completed, expired, and otherwise closed donations cannot be requested.

### View request status

    curl -i http://localhost:8080/api/receiver/requests \
      -H "Authorization: Bearer <RECEIVER_ACCESS_TOKEN>"

    curl -i http://localhost:8080/api/receiver/requests/21 \
      -H "Authorization: Bearer <RECEIVER_ACCESS_TOKEN>"

The list is filtered by the authenticated receiver's user ID. Reading another receiver's request returns 404 Not Found to avoid exposing its existence.

### Receiver API response codes

- 200 OK — donation listing/search or request lookup succeeded.
- 201 Created — request created.
- 400 Bad Request — missing/invalid donation ID or location search.
- 401 Unauthorized — missing, invalid, or expired token.
- 403 Forbidden — authenticated account does not have the RECEIVER role.
- 404 Not Found — donation or receiver-owned request does not exist.
- 409 Conflict — duplicate request, expired donation, or donation not open for requests.
- 503 Service Unavailable — database operation failed.

The receiver tests cover first and competing requests, duplicate prevention, closed donations, expiry handling, and request ownership. Run the complete suite with:

    cd Backend
    mvn test

## Phase 8 — Admin module

All routes below require an authenticated user with the ADMIN role. The seeded local admin account can be used to sign in; public registration cannot create administrators.

### Endpoints

| Method | Endpoint | Description |
|---|---|---|
| GET | /api/admin/dashboard | Aggregate user, donation, request, and feedback metrics |
| GET | /api/admin/users | List users without password hashes |
| GET | /api/admin/users?role=DONOR | Filter users by DONOR, RECEIVER, or ADMIN |
| GET | /api/admin/donations | List all donations |
| GET | /api/admin/requests | List all donation requests |
| GET | /api/admin/feedback | List submitted feedback |
| POST | /api/admin/users/{userId}/block | Block a donor or receiver account |
| POST | /api/admin/users/{userId}/unblock | Restore a donor or receiver account |

### Dashboard and operational views

The dashboard reports counts by user role and blocked state, donation lifecycle status, request status, total feedback, and average feedback rating. The users endpoint returns only ID, name, email, phone, address, role, and blocked status. Password hashes are never serialized in admin responses.

### Account moderation

Block and unblock actions run in a JDBC transaction and lock the target user row with SELECT ... FOR UPDATE. Administrators cannot block their own account or another ADMIN account. Repeating an action that already matches the current state is idempotent. Blocking a donor or receiver takes effect on their next authenticated request because authentication middleware reloads blocked-account status.

Example:

    curl -i -X POST http://localhost:8080/api/admin/users/25/block \
      -H "Authorization: Bearer <ADMIN_ACCESS_TOKEN>"

    curl -i -X POST http://localhost:8080/api/admin/users/25/unblock \
      -H "Authorization: Bearer <ADMIN_ACCESS_TOKEN>"

### Admin API response codes

- 200 OK — dashboard/listing or moderation action succeeded.
- 400 Bad Request — invalid role filter or user ID.
- 401 Unauthorized — missing, invalid, or expired token.
- 403 Forbidden — non-admin access, self-block attempt, or attempt to moderate an admin.
- 404 Not Found — target account does not exist.
- 503 Service Unavailable — database operation failed.

Run the backend tests from the Backend directory:

    mvn test

## Phase 9 — Feedback module

Feedback submission is available to authenticated DONOR and RECEIVER accounts. ADMIN accounts can review all submitted feedback through the Phase 8 admin endpoint. Public/anonymous feedback submission is not supported.

### Endpoints

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/feedback | Submit feedback |
| GET | /api/feedback/mine | List feedback submitted by the authenticated account |

### Submit feedback

    curl -i -X POST http://localhost:8080/api/feedback \
      -H "Authorization: Bearer <ACCESS_TOKEN>" \
      -H "Content-Type: application/json" \
      -d '{"message":"The food donation process was simple and helpful.","rating":5}'

The authenticated account ID is assigned by the backend; clients cannot submit feedback on behalf of another user. Messages are trimmed and must contain 1–2,000 characters. Ratings must be integers from 1 through 5.

### View your feedback

    curl -i http://localhost:8080/api/feedback/mine \
      -H "Authorization: Bearer <ACCESS_TOKEN>"

The result is scoped to the authenticated account. Users cannot provide a different user ID to read another person's feedback. Admins can review all feedback via GET /api/admin/feedback.

### Feedback API response codes

- 200 OK — own feedback listing succeeded.
- 201 Created — feedback submitted.
- 400 Bad Request — missing/blank/overlong message or rating outside 1–5.
- 401 Unauthorized — missing, invalid, or expired token.
- 403 Forbidden — account role is not DONOR or RECEIVER, or account is blocked.
- 503 Service Unavailable — feedback database operation failed.

The service tests cover successful submission, user scoping, and validation failures. Run the full suite with:

    cd Backend
    mvn test


## Phase 10 — Frontend application

The frontend is a responsive, dependency-free HTML/CSS/JavaScript application. It is served by the existing `com.sun.net.httpserver.HttpServer`; no separate frontend runtime, package manager, JavaScript framework, or CORS configuration is required.

### Run the application

From the repository root:

```bash
cd Backend
mvn clean test
mvn package
mvn dependency:copy-dependencies
java -Duser.timezone=UTC -cp "target/classes:target/dependency/*" com.fooddonation.Main
```

Open **http://localhost:8080/** in a browser. The server serves the frontend and API from the same origin. When starting the application from another working directory, set `FRONTEND_DIR` to the absolute or relative path of the repository's `Frontend` directory.

### Available screens

- **Donor:** overview metrics, create a food donation, list owned donations, inspect receiver requests, accept/reject pending requests, and view donation history.
- **Receiver:** browse open donations, search by pickup location, submit a request, inspect request status/details, and submit or review personal feedback.
- **Admin:** platform dashboard, role-filtered user directory, donor/receiver account block/unblock controls, all donations, all requests, and feedback review.

Navigation and data are role-aware. The browser sends the bearer token returned by registration or login in the `Authorization` header. The token is kept in `sessionStorage` for the current browser tab, removed on sign-out, and validated against `GET /api/auth/me` when the app opens. Admin registration remains disabled; use the development admin seeded by `db/sample_data.sql`.

### Frontend and API integration

The application calls the existing endpoints under `/api`. It relies on backend authorization and ownership checks; it does not treat client-side role visibility as a security boundary. User-provided text is escaped before being inserted into the page. Donation date/time inputs are converted from the browser's local timezone to UTC before submission; API `LocalDateTime` values are interpreted as UTC and converted back to local time for display. The static handler supports GET/HEAD, confines real-path resolution to the configured frontend directory (including symlink checks), disallows hidden files, limits asset size, and sets content-type and browser security headers.

The backend JSON helper serializes and parses `LocalDateTime` values as ISO-8601 text using an explicit Gson type adapter. These values represent UTC in the database and API contract. The frontend performs timezone conversion at the user-input/display boundary.

### Notes on current API response detail

The current donor/admin request responses expose request and account IDs rather than joined account names. The UI displays those IDs instead of inventing donor/receiver profile data. The request endpoints remain responsible for enforcing ownership and role permissions.


## Phase 11 — Final integration, verification, and deployment

Phase 11 closes the project with cross-layer corrections, regression coverage, continuous integration, and a reproducible single-host deployment definition.

### Integration corrections

- Browser `datetime-local` values are local to the visitor's timezone. The frontend converts them to UTC before sending donation timestamps; API UTC values are converted back to the browser's local time for display. Run the JVM with `-Duser.timezone=UTC` so JDBC `Timestamp` conversions preserve the UTC `DATETIME` contract.
- `HttpJson` uses an explicit Gson `TypeAdapter<LocalDateTime>` for ISO timestamp serialization and deserialization.
- The static frontend handler resolves real paths and rejects symbolic links that escape the configured frontend directory. It also rejects hidden paths, unsupported methods, and oversized assets.
- Donation quantity is displayed without inventing a unit because the database stores a decimal quantity but does not define a unit of measure.

### Regression tests

The Maven suite now includes focused tests for:

- ISO `LocalDateTime` JSON round-trips and null values.
- Frontend root and asset serving, MIME types, security headers, HEAD support, unsupported methods, hidden-file access, directory traversal, and symlink escape attempts.

### Continuous integration

GitHub Actions runs on pushes and pull requests to `main`. It checks the frontend JavaScript syntax, initializes a disposable MySQL 8 database from the checked-in schema and seed scripts, then runs:

```bash
mvn -B -ntp -f Backend/pom.xml clean verify
```

The existing database integration tests are enabled in CI with `RUN_DB_INTEGRATION_TESTS=true`. Check the repository's Actions tab for the result associated with each commit.

### Run with Docker Compose

```bash
cp .env.example .env
# Edit .env and replace all example passwords.
docker compose up --build -d
./scripts/smoke-test.sh
```

Open `http://127.0.0.1:8080/`. The app is bound to loopback by default. See [Deployment.md](Deployment.md) for administrator password rotation, database persistence, and deployment security limits.

### Verification boundary

The CI workflow is configured to run the complete Maven unit and opt-in MySQL integration suite. The current execution environment does not have Maven or Docker installed, so those commands could not be run locally during this phase. The new regression tests and container workflow must be confirmed by the GitHub Actions result after the commit is pushed. The local JavaScript syntax check is performed separately.

## Implementation status
- [x] Step 0: repository skeleton and project files
- [x] Phase 1: Maven configuration, environment-based DB settings, Core Java HTTP server, health endpoint
- [x] Phase 2: MySQL schema, reference categories, and BCrypt admin seed
- [x] Phase 3: Java model classes, enums, and DAO interfaces
- [x] Phase 4: JDBC connection helper, DAO implementations, unit tests, and opt-in integration test
- [x] Phase 5: registration, login, BCrypt verification, bearer tokens, blocked-user checks, and role middleware
- [x] Phase 6: donor workflows and transactional request decisions
- [x] Phase 7: receiver discovery, request submission, status lookup, and transaction protection
- [x] Phase 8: admin dashboard, operational listings, and safe account moderation
- [x] Phase 9: authenticated feedback submission and user-scoped feedback history
- [x] Phase 10: responsive role-based frontend, same-origin static serving, and date-safe JSON serialization
- [x] Phase 11: final integration corrections, regression tests, CI workflow, Docker deployment, and smoke checks

The project includes a single-host Docker Compose setup and CI workflow. See [Deployment.md](Deployment.md) for startup, smoke checks, administrator password rotation, and operational limits.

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

