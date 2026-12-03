# Deployment and verification

This repository includes a Docker Compose setup for a **single-host demonstration deployment**. It is not a claim that the application is production-hardened for direct public internet exposure.

## Requirements

- Docker Engine with the Docker Compose v2 plugin
- A host with ports available for the app (default 8080)
- A modern browser

## Start the application

From the repository root:

```bash
cp .env.example .env
```

Edit `.env` and set unique, strong values for `MYSQL_ROOT_PASSWORD` and `DB_PASSWORD`. Do not commit `.env`.

Start the services:

```bash
docker compose up --build -d
docker compose ps
```

The app is published on `127.0.0.1` by default. Open <http://127.0.0.1:8080/> on the host. To change the local port, set `APP_PORT` in `.env`.

The database container runs the schema and sample-data scripts on its first initialization. The named `food_donation_db` volume preserves database data across container recreation. Initialization scripts are not re-run against an existing, non-empty data volume.

## Local demonstration administrator

The sample-data script seeds this development-only account:

| Field | Value |
|---|---|
| Email | `admin@fooddonation.local` |
| Password | `FoodAdmin@2026` |

**Do not expose the application using this default password.** Replace the account's password before any shared use. The application currently has no password-change screen or password-reset workflow.

To generate a BCrypt password hash locally after the Maven dependencies have been downloaded:

```bash
cd Backend
mvn dependency:copy-dependencies
jshell --class-path "target/dependency/jbcrypt-0.4.jar"
```

At the JShell prompt, generate a cost-12 hash using your own password:

```java
import org.mindrot.jbcrypt.BCrypt;
BCrypt.hashpw("replace-this-with-a-unique-password", BCrypt.gensalt(12));
```

Copy the resulting hash, then open a MySQL session:

```bash
docker compose exec database mysql -uroot -p food_donation
```

Run this statement after replacing the placeholder with the generated hash:

```sql
UPDATE users
SET password_hash = '<generated-bcrypt-hash>'
WHERE email = 'admin@fooddonation.local' AND role = 'ADMIN';
```

The hash is stored in MySQL; the plaintext password is not. If you later delete the database volume and initialize the database from scratch, the sample seed runs again. For a new environment, update `db/sample_data.sql` with a newly generated hash before the first database initialization.

## Smoke verification

With the app running, run:

```bash
./scripts/smoke-test.sh
```

The script checks the frontend document and assets, the health endpoint, and that donor, receiver, and admin APIs reject anonymous requests with HTTP 401.

For a custom host/port:

```bash
BASE_URL=http://127.0.0.1:8080 ./scripts/smoke-test.sh
```

These smoke checks do not replace role-authenticated end-to-end tests. Create donor and receiver accounts through the UI, use the seeded (and password-rotated) admin account, then exercise the matching workflows with the database running.

## Continuous integration

The GitHub Actions workflow at `.github/workflows/ci.yml`:

1. Checks JavaScript syntax with Node.js.
2. Starts a disposable MySQL service.
3. Initializes the schema and sample data.
4. Runs Maven verification, including the opt-in database integration tests.

Pull requests and pushes to `main` run the same verification workflow. Check the Actions tab for the actual result of each commit.

## Operations and security limits

The current implementation is a single-process learning project. Before a real public deployment, address these limits:

- **Sessions are in memory.** All access tokens are lost when the server restarts. Run one application instance only; horizontal scaling requires shared/persistent session storage.
- **No password-reset or password-change workflow exists.** Rotate the seeded development administrator hash before shared use.
- **No request rate limiting or account lockout is implemented.** Add abuse controls before exposing authentication endpoints publicly.
- **Terminate HTTPS at a trusted reverse proxy.** Keep the Java app bound to loopback as configured and do not expose the MySQL service to the public network.
- **Use database TLS and managed secrets** in production. The Compose JDBC URL uses `useSSL=false` for its private local Docker network and is not a production TLS configuration.
- **Back up the database volume.** `docker compose down -v` deletes the named database volume and all stored user, donation, request, and feedback data.
- **Review food-safety and privacy obligations** for the jurisdiction and operating model before real-world use.

The Docker setup is intended to make the complete project easy to run and demonstrate on one machine. It should not be treated as a production security certification.
