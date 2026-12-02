# Food Donation Management System

A Core Java web application that connects food donors with receivers such as NGOs, orphanages, and old-age homes.

## Technology
- Java 17+
- Built-in `com.sun.net.httpserver.HttpServer` (no web framework)
- JDBC with MySQL
- Maven for dependency management
- MySQL Connector/J, Gson, BCrypt (`jbcrypt`), and JUnit 5

## Repository structure
```text
Food_Donation/
├── Backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/fooddonation/
│       │   ├── controllers/
│       │   ├── services/
│       │   ├── dao/
│       │   ├── models/
│       │   ├── util/
│       │   └── Main.java
│       └── resources/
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
``
Expected response:
```http
HTTP/1.1 200 OK
Content-Type: application/json; charset=UTF-8

{"status":"UP","service":"food-donation-backend"}
``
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

The database stores a BCrypt hash, not the plaintext password. This is a development-only account; change its password before using the database outside a local environment. The login endpoint is not implemented until Phase 5.

### Database design notes
- Donation quantity is stored as a positive `DECIMAL(10,2)` value.
- Food category values are constrained through a foreign key to `categories`.
- `prepared_time` and `expiry_time` are stored as `DATETIME`; the backend must consistently write and interpret them in UTC.
- Expiry cannot be enforced with a table CHECK against the current time. Availability queries and the expiry-handling phase must exclude records where `expiry_time <= UTC_TIMESTAMP()` and mark them expired as appropriate.
- Donor/receiver role ownership is enforced by backend authorization in later phases; foreign keys alone only guarantee that the referenced user exists.

## Implementation status
- [x] Step 0: repository skeleton and project files
- [x] Phase 1: Maven configuration, environment-based DB settings, Core Java HTTP server, health endpoint
- [x] Phase 2: MySQL schema, reference categories, and BCrypt admin seed
- [ ] Phase 3: models and DAO interfaces
- [ ] Phase 4: JDBC implementation and tests
- [ ] Phase 5 onward: application features

The frontend intentionally contains only `.gitkeep` until the final frontend phase.
