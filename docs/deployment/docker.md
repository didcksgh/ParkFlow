
# ParkFlow V3 — Docker Deployment

## Overview

ParkFlow provides a reproducible local runtime using Docker
and Docker Compose.

The Spring Boot application and MySQL database run in
separate containers. The existing CLI runs on the host
machine and communicates with the application through HTTP.

## Requirements

- Docker Engine or Docker Desktop
- Docker Compose V2
- JDK 21 (required only for running the CLI or Maven tests
  on the host)
- Available host ports: 8080 and 3306

## Architecture

```mermaid
flowchart TD
    CLI["CLI / HTTP Client"]

    subgraph Docker["Docker Compose"]
        APP["Spring Boot Application"]
        DB["MySQL 8.4"]
        VOL[("mysql-data Volume")]

        APP -->|"JDBC: mysql:3306"| DB
        DB --> VOL
    end

    CLI -->|"HTTP: localhost:8080"| APP
```

The application uses the Compose service name `mysql`
for database connectivity.

MySQL data is stored in a named volume independently
of the container lifecycle.

## 1. Environment Configuration

Create a local environment file:

```bash
cp .env.example .env
```

Replace the placeholder values with your own credentials
before starting the application.

| Variable | Description |
| --- | --- |
| MYSQL_ROOT_PASSWORD | MySQL root password |
| MYSQL_USER | Application database username |
| MYSQL_PASSWORD | Application database password |
| ADMIN_KEY | Administrator authentication key |

The `.env` file is excluded from Git and the Docker build
context. Do not commit real credentials.

Validate the Compose configuration:

```bash
docker compose config --quiet
```

## 2. Build and Start

From the repository root:

```bash
docker compose up -d --build
```

The application image uses a multi-stage Docker build:

- Build stage: Maven and JDK 21
- Runtime stage: Eclipse Temurin JRE 21

The application runs as a non-root user.

MySQL must pass its database health check before the
application starts. Flyway initializes or validates the
database migrations, and Hibernate validates the schema.

## 3. Check Application Status

```bash
docker compose ps
docker compose logs --tail=100 app
```

After the application finishes starting, verify the API:

```bash
curl -i http://localhost:8080/lots/1/space/summary
```

A newly initialized database contains one parking lot
with three floors and 45 parking spaces.

Expected response for an empty parking lot:

```json
{
  "total_space_count": 45,
  "occupied_space_count": 0,
  "available_space_count": 45
}
```

## 4. Connect the CLI

From a separate host terminal:

```bash
./mvnw compile exec:java \
  -Dexec.mainClass=com.parkflow.cli.ConsoleController \
  -Dexec.args=http://localhost:8080
```

The CLI connects to parking lot 1 by default.

To access administrator functionality, select the Admin
Menu and enter the administrator key configured in `.env`.

## 5. Restart the Application

```bash
docker compose restart app
```

Parking sessions and parking-space occupancy are retained
because application state is persisted in MySQL.

## 6. Stop and Recreate Containers

Stop and remove the containers:

```bash
docker compose down
```

Start the services again:

```bash
docker compose up -d
```

The existing database volume is retained and reused.

To rebuild the application after source-code changes:

```bash
docker compose up -d --build
```

## 7. Database Persistence

The MySQL data directory is mounted to the `mysql-data`
named volume.

| Command | Database data retained |
| --- | --- |
| `docker compose stop` | Yes |
| `docker compose restart` | Yes |
| `docker compose down` | Yes |
| `docker compose up --force-recreate` | Yes |
| `docker compose down -v` | No |

WARNING: `docker compose down -v` removes the database
volume and permanently deletes its stored parking data.

Use this command only when intentionally resetting the
local database and its contents are no longer needed.

Changing MySQL initialization credentials in `.env` does
not automatically update existing database accounts.

## 8. Run Automated Tests

With Docker available on the host:

```bash
./mvnw clean verify
```

The test suite includes MySQL integration tests using
Testcontainers.

Tests are executed separately from the Docker image build.

## 9. Manual Deployment Verification

The following scenarios were verified during V3 development:

- Docker image build and non-root runtime configuration
- MySQL readiness and application startup
- REST API connectivity
- Administrator authentication
- CLI connectivity
- Vehicle entry and exit
- Parking-space allocation
- Parking-session persistence after application restart
- Database persistence after container recreation
- Session ID counter persistence
- Clean database initialization using a separate volume
- Flyway migration and initial parking-space creation

## 10. Troubleshooting

### Port already in use

Ensure that another application or container is not using
host ports 8080 or 3306.

### Database fails its health check

```bash
docker compose logs --tail=100 mysql
```

Check whether the configured database credentials match
the existing MySQL accounts.

### Application fails to start

```bash
docker compose logs --tail=100 app
```

Check database connectivity, Flyway migration errors,
and required environment variables.

### CLI cannot connect

Confirm that the application has finished starting and
that the API responds at `http://localhost:8080`.

## Scope and Limitations

This Docker configuration is intended for reproducible
local development and portfolio demonstration.

It does not provide production-grade secret management,
TLS termination, database backups, high availability,
or automated deployment infrastructure.

The application and database ports are bound to the
host loopback interface.
