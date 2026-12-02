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
├── Frontend/
│   └── .gitkeep
├── .gitignore
└── README.md
```

## Phase 1 — Project setup

### Requirements
- JDK 17 or newer
- Maven 3.8 or newer

### Configure the database connection
The application reads these environment variables (database creation and schema setup are part of Phase 2):

| Variable | Default |
|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/food_donation?useSSL=false&serverTimezone=UTC` |
| `DB_USERNAME` | `root` |
| `DB_PASSWORD` | empty |
| `PORT` | `8080` |

Do not commit database credentials.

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
```
Only `GET` is supported by the health endpoint. Other methods return HTTP `405 Method Not Allowed`.

## Implementation status
- [x] Step 0: repository skeleton and project files
- [x] Phase 1: Maven configuration, environment-based DB settings, Core Java HTTP server, health endpoint
- [ ] Phase 2: MySQL schema and sample data
- [ ] Phase 3: models and DAO interfaces
- [ ] Phase 4: JDBC implementation and tests
- [ ] Phase 5 onward: application features

The frontend intentionally contains only `.gitkeep` until the final frontend phase.
