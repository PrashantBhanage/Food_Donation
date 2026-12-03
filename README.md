# ShareBite — Food Donation Management System

A simple role-based food donation web application built with **Core Java, HTML, CSS, MySQL and JDBC**.

## Technology used

| Layer | Technology |
|---|---|
| Backend | Core Java 17+ |
| Web server | Java built-in `HttpServer` |
| Frontend | HTML5 and CSS3 |
| Database | MySQL 8.0+ |
| Database connectivity | JDBC + MySQL Connector/J |

There is no Maven, Docker, Spring Boot, Tomcat, Node.js, JavaScript framework, JSON library, or password-hashing library. Passwords are hashed using Java's built-in `PBKDF2WithHmacSHA256` implementation.

## Features

- Donor registration and login.
- Publish food donations with category, quantity, preparation time, expiry time and pickup location.
- Review incoming receiver requests and accept or reject them.
- Receiver registration and login.
- Browse and search available donations by pickup location.
- Request a donation and view request status.
- Admin dashboard with user, donation, request and feedback summaries.
- Admin can block or unblock donor and receiver accounts.
- Donors and receivers can submit feedback.
- Passwords are salted and hashed; database access uses JDBC `PreparedStatement` parameters.

## Project structure

```text
Food_Donation/
├── src/com/fooddonation/Main.java
├── Frontend/
│   ├── index.html
│   └── styles.css
├── db/
│   ├── schema.sql
│   └── sample_data.sql
├── lib/
│   └── README.md
├── .gitignore
└── README.md
```

## Run on Linux

### 1. Install Java and MySQL

Install JDK 17 or newer and MySQL Server using the package source for your Linux distribution. Start the MySQL service and make sure you can connect with the MySQL command-line client.

Check Java:

```bash
java -version
javac -version
```

### 2. Download the JDBC driver

Download MySQL Connector/J from [MySQL Connector/J](https://dev.mysql.com/downloads/connector/j/), extract the archive, and copy its JAR file to:

```text
lib/mysql-connector-j.jar
```

This is the JDBC driver that lets Java connect to MySQL. No build tool is used.

### 3. Create the database

From the project root:

```bash
mysql -u root -p < db/schema.sql
mysql -u root -p < db/sample_data.sql
```

The scripts create the `food_donation` database, five tables, two food categories and a local administrator account.

### 4. Configure database access

Set the database username and password in the terminal before starting the application. Example:

```bash
export DB_USERNAME=root
export DB_PASSWORD='your_mysql_password'
export DB_URL='jdbc:mysql://localhost:3306/food_donation?useSSL=false&serverTimezone=UTC'
```

The defaults are `root` with an empty password and the local database URL above. Change them to match your MySQL configuration.

### 5. Compile Java

Run this from the repository root:

```bash
mkdir -p out
javac -cp 'lib/mysql-connector-j.jar' -d out src/com/fooddonation/Main.java
```

### 6. Start the application

```bash
java -cp 'out:lib/mysql-connector-j.jar' com.fooddonation.Main
```

Open [http://localhost:8080](http://localhost:8080) in your browser. To use another port, set `PORT` before starting the application.

## Local administrator account

| Field | Value |
|---|---|
| Email | `admin@fooddonation.local` |
| Password | `FoodAdmin@2026` |

This account is for local demonstrations only. Change the password or remove the seed account before using the application in a shared environment.

## How the application works

- The Java `HttpServer` receives browser requests and serves HTML pages.
- HTML forms submit URL-encoded values to Java route handlers.
- Java validates the submitted values and uses JDBC to run SQL statements against MySQL.
- CSS is served as a static file from `Frontend/styles.css`.
- Sessions are held in memory and use an HTTP-only cookie. All sessions end when the Java process restarts.
- All database queries that accept user input use prepared statements.

## Important notes

This is a local learning/college project, not a production deployment. It does not provide HTTPS, persistent sessions, password reset, email verification, rate limiting or automated backups. Do not expose the development instance directly to the public internet. Use a strong MySQL password and replace the seeded admin credentials before sharing the project.