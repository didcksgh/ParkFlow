# ParkFlow — Parking Space Allocation & Management

ParkFlow V3 is a Java/Spring Boot backend prototype that assigns individual parking spaces at vehicle entry and manages their logical occupancy throughout each parking session.

Instead of requiring drivers to search for an available space, the system returns a specific parking location using a deterministic, priority-based allocation policy. It focuses on **consistent allocation under concurrent requests, durable parking-session state, and reproducible local deployment**.

The initial configuration contains one parking lot with three basement floors and 45 parking spaces. Drivers and administrators interact with the REST API through a terminal-based HTTP client (CLI).

**Java 21 · Spring Boot 4.2.0 · MySQL 8.4 · JPA · Flyway · Docker Compose · Testcontainers**

[API Contract](docs/api/api-contract.md) · [Docker Deployment Guide](docs/deployment/docker.md)

## Allocation Simulation

A reproducible, model-based analysis illustrates how
advance parking-space assignment can eliminate unsuccessful
availability inspections under simplified assumptions.

At 80% occupancy, the sequential-search baseline produced
an average of 3.60 unsuccessful inspections per arrival.

These results do not represent measured real-world
congestion or travel-time improvements.

See the [Allocation Simulation](docs/analysis/allocation-simulation.md)
for methodology, results, limitations and reproduction instructions.

## 1. Problem and solution

In free-choice parking facilities, drivers may have to inspect multiple spaces or floors before finding an available spot. At high utilization, this additional movement can contribute to congestion inside a parking facility.

ParkFlow approaches this problem by moving the space-selection decision to the backend:

1. A vehicle enters with its license plate number.
2. The server selects the highest-priority available space and creates a parking session atomically.
3. The driver receives the assigned floor and space number, displayed by the CLI as a label such as `B1-01`.
4. The space remains logically assigned until the session is completed, reallocated, or deleted by an administrator.

The policy prioritizes lower basement-floor numbers, then lower space numbers within each floor. This is a simple proximity heuristic, not a shortest-path algorithm or a measured model of traffic flow.

```text
Highest priority                                 Lowest priority
B1-01 ... B1-15  ->  B2-01 ... B2-15  ->  B3-01 ... B3-15
```

**Scope:** `OCCUPIED` means assigned to an active session, not physically verified vehicle occupancy. The design assumes controlled access to individual spaces and driver compliance. No barriers, sensors, cameras, or other parking hardware are integrated. Reduced real-world search time or congestion has not been measured.

## 2. Features

| Driver / public API | Administrator API |
| --- | --- |
| View lot-level availability | Verify the shared administrator key |
| Enter a vehicle and receive an assigned space | View floor-level availability and individual spaces |
| Exit a vehicle and calculate the parking fee | Correct the plate number of an active or completed session |
| Look up a session by ID | Automatically reallocate an active session |
| View parking history by license plate | Hard-delete active or completed sessions |

- Prevents duplicate active sessions for the same plate, duplicate space assignments, and entry beyond capacity.
- Persists active and completed sessions, assignments, and the lot-scoped session ID counter in MySQL.
- Uses transactional mutations and database constraints to protect consistency under concurrent requests.
- Provides structured application error responses and bounded client recovery for selected ambiguous network failures.

## 3. Architecture

```mermaid
flowchart TD
    CLI[Host CLI / ConsoleController] --> CLIENT[ParkingApiClient]
    CURL[Other HTTP clients] -->|HTTP / JSON| AUTH
    CLIENT -->|HTTP / JSON| AUTH[AdminKeyInterceptor]
    subgraph APP[Spring Boot application]
        AUTH -->|Public route or valid key| REST[REST controllers]
        AUTH -->|Invalid key| DENIED[401 Unauthorized]
        REST --> SERVICE[ParkingService]
        SERVICE --> DOMAIN[Domain rules and fee policy]
        SERVICE --> REPO[Spring Data JPA repositories]
        FLYWAY[Flyway migrations]
    end
    REPO -->|JDBC| DB[(MySQL 8.4 / InnoDB)]
    FLYWAY --> DB
    DB --> VOL[(Docker named volume)]
```

| Component | Responsibility |
| --- | --- |
| `ConsoleController` / `ParkingApiClient` | Menu navigation, HTTP requests, DTO serialization, response handling and bounded recovery |
| REST controllers / `GlobalExceptionHandler` | Request validation, DTO mapping, HTTP status codes and application errors |
| `AdminKeyInterceptor` | Method-and-route allowlist for public APIs; shared-key verification for protected routes |
| `ParkingService` | Business operations, allocation coordination and transaction boundaries |
| Domain model | Session and space rules, license plate validation and parking fee calculation |
| JPA repositories / MySQL | Candidate selection, persistence, locking and database-level invariants |

The server is authoritative for assignments, timestamps, and session state. The CLI does not independently select or reserve parking spaces.

## 4. Engineering decisions

### Deterministic allocation and logical occupancy

The repository selects the first eligible space ordered by `floor_number ASC, space_number ASC`, using a `NOT EXISTS` query against active sessions. The service requests only the first candidate.

Space availability is derived from whether an active session references that space (`exit_time IS NULL`). There is no independently persisted occupancy flag or counter to synchronize with session state. Completed sessions retain their last assigned location without blocking future allocation.

### Transaction management and concurrency

Entry, exit, plate correction, reallocation, and deletion use `READ_COMMITTED` transactions and acquire a `PESSIMISTIC_WRITE` lock on the requested parking lot row before reading or changing parking state. This serializes application writes within a lot, keeping candidate selection and assignment in the same transaction. Read-only parking queries use `REPEATABLE_READ` for consistency within each response.

Database constraints independently enforce active-plate and active-space uniqueness. A failed transaction rolls back its uncommitted changes, including the session ID counter update on entry. Handled lock failures return `503 PARKING_LOT_BUSY`.

The trade-off is lower potential write throughput under contention because mutations in the same lot are serialized. Separate availability requests may also observe different committed snapshots. Production throughput and latency have not been benchmarked.

### Administrator authentication and mutation recovery

- Five public operations are explicitly allowlisted by HTTP method and MVC route pattern. The remaining routes intercepted under `/lots/**` and `/admin/**` require `Authorization: Bearer <admin_key>` on every request.
- The key is externally configured; a missing or blank key prevents normal web application startup. Verification does not create a login session or issue a token.
- Reallocation is non-idempotent: after an ambiguous transport failure, the CLI performs at most one session lookup and never automatically resends the POST.
- Deletion is idempotent in its intended effect: after an ambiguous transport failure, the CLI performs one lookup and may retry the same DELETE once if the session still exists.
- A lost response or timeout does not establish whether the server committed or rolled back a mutation. The client does not automatically replay entry, exit, or plate correction.

These mechanisms are intended for a trusted local environment, not production authentication or general-purpose fault recovery.

## 5. Database design

```mermaid
erDiagram
    PARKING_LOT ||--o{ PARKING_FLOOR : contains
    PARKING_FLOOR ||--o{ PARKING_SPACE : contains
    PARKING_SPACE ||--o{ PARKING_SESSION : referenced_by
    PARKING_LOT {
        int lot_id PK
        bigint next_session_id
    }
    PARKING_FLOOR {
        int lot_id PK, FK
        int floor_number PK
    }
    PARKING_SPACE {
        int lot_id PK, FK
        int space_id PK
        int floor_number FK
        int space_number
    }
    PARKING_SESSION {
        int lot_id PK, FK
        bigint session_id PK
        int space_id FK
        varchar plate_number
        timestamp entry_time
        timestamp exit_time
        int parking_fee_krw
        varchar active_plate_number
        int active_space_id
    }
```

| Table | Primary key | Purpose |
| --- | --- | --- |
| `parking_lot` | `(lot_id)` | Lot identity and durable next-session ID counter |
| `parking_floor` | `(lot_id, floor_number)` | Configured floors, including floors without spaces |
| `parking_space` | `(lot_id, space_id)` | Stable space identity and unique floor/space location |
| `parking_session` | `(lot_id, session_id)` | Active and completed visits with their latest assignment |

**Key integrity rules**

- Composite foreign keys enforce same-lot relationships between floors, spaces, and sessions.
- `UNIQUE (lot_id, floor_number, space_number)` prevents duplicate space locations.
- Virtual generated columns `active_plate_number` and `active_space_id` contain the plate and space ID only when `exit_time IS NULL`; otherwise, they are `NULL`.
- Unique constraints on `(lot_id, active_plate_number)` and `(lot_id, active_space_id)` enforce active-session uniqueness while permitting completed history to reference previously used plates and spaces.
- CHECK constraints enforce positive identifiers, valid plate length, nonnegative fees, exit chronology, and consistent exit-time/fee nullability. Full plate-format validation is handled by the application.
- An index on `(lot_id, plate_number, entry_time)` supports plate-based session history queries.
- Session IDs are lot-scoped and are not reused after normal restarts or hard deletion within the retained database. The counter is persisted in `parking_lot` and incremented within the entry transaction.

Flyway creates the schema and seeds lot `1` with floors B1–B3 and 15 spaces per floor. Hibernate validates the schema instead of modifying it. Timestamps use Java `Instant` and MySQL `TIMESTAMP(6)` with UTC configuration.

Migration files: [Schema](src/main/resources/db/migration/V1__create_parking_schema.sql) · [Initial parking lot](src/main/resources/db/migration/V2__initialize_parking_lot.sql)

## 6. Getting started

### Requirements

- Docker Engine or Docker Desktop with Docker Compose V2
- Available host ports `8080` and `3306`
- JDK 21 for the host CLI and Maven tests (not required on the host to build and start the Docker services)
- Internet access for the initial dependency and image downloads

Commands below assume a Bash-compatible terminal (Linux, macOS, or WSL). Windows users can run the Maven Wrapper through `mvnw.cmd` with equivalent arguments.

### Start the backend

```bash
git clone https://github.com/didcksgh/ParkFlow.git
cd ParkFlow

# First-time setup only; do not overwrite an existing .env.
cp .env.example .env
```

Edit `.env` and replace the example credentials before starting the services:

| Variable | Purpose |
| --- | --- |
| `MYSQL_ROOT_PASSWORD` | MySQL root password |
| `MYSQL_USER` | Application database username |
| `MYSQL_PASSWORD` | Application database password |
| `ADMIN_KEY` | Shared administrator key |

The actual `.env` is excluded from version control and the Docker build context. Do not commit credentials. Changing MySQL initialization credentials after a database volume has been initialized does not automatically change existing database accounts.

```bash
docker compose config --quiet
docker compose up -d --build
docker compose ps
docker compose logs --tail=100 app
```

Docker Compose runs the application and MySQL in separate containers. The application uses a multi-stage build, runs as a non-root user, and starts after the MySQL health check passes. Flyway applies migrations and Hibernate validates the schema. Both published ports are bound to the host loopback interface.

After the application finishes starting, check the API:

```bash
curl -i http://localhost:8080/lots/1/space/summary
```

Expected body for a freshly initialized empty lot (`200 OK`):

```json
{
  "total_space_count": 45,
  "occupied_space_count": 0,
  "available_space_count": 45
}
```

### Run the interactive CLI

In a separate host terminal, from the repository root:

```bash
./mvnw compile exec:java \
  -Dexec.mainClass=com.parkflow.cli.ConsoleController \
  -Dexec.args=http://localhost:8080
```

The CLI defaults to `http://localhost:8080` and lot `1`. The Maven Exec Plugin may be downloaded on the first invocation.

```text
========== ParkFlow ==========
1. View Available Parking Spaces
2. Enter Vehicle
3. Exit Vehicle
4. Search Parking Session
5. View Vehicle Parking History
6. Admin Menu
0. Exit
```

Select option `6` and enter the configured `ADMIN_KEY` to access:

```text
========== ParkFlow Admin ==========
1. View Detailed Parking Availability
2. Update License Plate
3. Reallocate Parking Space
4. Delete Parking Session
0. Return to Main Menu
```

Administrator key input is hidden when a Java Console is available; otherwise, the CLI warns that input cannot be hidden. Hard deletion requires confirmation before the initial request.

### Restart or stop

```bash
# Restart only the application.
docker compose restart app

# Stop and remove containers; keep the database volume.
docker compose down

# Recreate the services using the retained database.
docker compose up -d
```

MySQL uses the `mysql-data` named volume. Normal container removal and recreation preserve the database when the same Compose project and volume are reused. **Do not use `docker compose down -v` unless you intend to permanently remove the local database volume.**

See the [Docker Deployment Guide](docs/deployment/docker.md) for troubleshooting and additional commands.

## 7. REST API

Base URL: `http://localhost:8080`. JSON fields use `snake_case`. Public routes require no administrator key; protected routes require a valid Bearer key for every request.

| Method | Endpoint | Access | Success |
| --- | --- | --- | --- |
| GET | `/lots/{lot_id}/space/summary` | Public | 200 |
| POST | `/lots/{lot_id}/parking_sessions` | Public | 201 |
| POST | `/lots/{lot_id}/parking_sessions/exit` | Public | 200 |
| GET | `/lots/{lot_id}/parking_sessions/{session_id}` | Public | 200 |
| GET | `/lots/{lot_id}/parking_sessions?plate_number={plate}` | Public | 200 |
| GET | `/admin/auth/verify` | Admin | 204 |
| GET | `/lots/{lot_id}/floors` | Admin | 200 |
| GET | `/lots/{lot_id}/floors/{floor_number}/spaces` | Admin | 200 |
| PATCH | `/lots/{lot_id}/parking_sessions/{session_id}` | Admin | 200 |
| POST | `/lots/{lot_id}/parking_sessions/{session_id}/reallocate` | Admin | 200 |
| DELETE | `/lots/{lot_id}/parking_sessions/{session_id}` | Admin | 204 |

### Reproduce the core workflow with cURL

Use an empty local database for the exact first-assignment example below, or a plate that does not already have an active session. Do not use real vehicle data for demonstrations.

```bash
BASE_URL=http://localhost:8080
LOT_URL="$BASE_URL/lots/1"
PLATE='123가4567'

# 1. Check availability.
curl -i "$LOT_URL/space/summary"

# 2. Enter and receive the assigned location and session ID.
curl -i -X POST "$LOT_URL/parking_sessions" \
  -H 'Content-Type: application/json' \
  -d "{\"plate_number\":\"$PLATE\"}"
```

Example response for the first entry in a newly initialized database (`201 Created`, with `Location: /lots/1/parking_sessions/1`):

```json
{
  "lot_id": 1,
  "session_id": 1,
  "floor_number": 1,
  "space_number": 1
}
```

Use the actual returned session ID in the following commands:

```bash
read -r -p 'Returned session ID: ' SESSION_ID

# 3. Retrieve the active session.
curl -i "$LOT_URL/parking_sessions/$SESSION_ID"

# 4. Exit and calculate the fee.
curl -i -X POST "$LOT_URL/parking_sessions/exit" \
  -H 'Content-Type: application/json' \
  -d "{\"plate_number\":\"$PLATE\"}"

# 5. Retrieve the completed session and plate history.
curl -i "$LOT_URL/parking_sessions/$SESSION_ID"
curl -i -G "$LOT_URL/parking_sessions" \
  --data-urlencode "plate_number=$PLATE"

# 6. Check that the space has been released.
curl -i "$LOT_URL/space/summary"
```

An active session has null `exit_time` and `parking_fee_krw`. On exit, both are populated (the calculated fee can be zero), while the last assigned location remains in the session. History is ordered by entry time descending, then session ID descending.

### Verify protected access

```bash
# Missing key: 401 Unauthorized.
curl -i "$BASE_URL/admin/auth/verify"

# Enter the configured key without placing its value in shell history.
read -r -s -p 'Admin key: ' ADMIN_KEY
printf '\n'

# Valid key: 204 No Content.
curl -i -H "Authorization: Bearer $ADMIN_KEY" \
  "$BASE_URL/admin/auth/verify"

# Detailed availability: 200 OK with a valid key.
curl -i -H "Authorization: Bearer $ADMIN_KEY" "$LOT_URL/floors"
curl -i -H "Authorization: Bearer $ADMIN_KEY" "$LOT_URL/floors/1/spaces"

unset ADMIN_KEY
```

The expanded header can be visible in local process arguments while cURL runs. These examples are for trusted local testing only. Use the CLI or the [API Contract](docs/api/api-contract.md) for administrative correction, reallocation and deletion workflows. Avoid destructive requests against data you want to retain.

### Error handling

Application errors include a stable `error_code` and a human-readable `msg`:

```json
{
  "error_code": "ADMIN_KEY_INVALID",
  "msg": "Invalid or missing admin key."
}
```

| Status | Error code |
| --- | --- |
| 400 | `PLATE_NUMBER_INVALID` |
| 401 | `ADMIN_KEY_INVALID` |
| 404 | `PARKING_LOT_NOT_FOUND`, `PARKING_SESSION_NOT_FOUND`, `PARKING_FLOOR_NOT_FOUND` |
| 409 | `VEHICLE_ALREADY_PARKED`, `PARKING_LOT_FULL`, `PARKING_SESSION_ALREADY_EXITED` |
| 500 | `INTERNAL_SERVER_ERROR` (handled internal state errors) |
| 503 | `PARKING_LOT_BUSY` (handled lock failures) |

Other framework-level errors may use a different response format. See the [complete API specification](docs/api/api-contract.md) for DTOs, business invariants and recovery policies.

### Parking fee policy

Elapsed time is truncated to whole minutes. The first 30 minutes are free, and each started 10-minute block of the remaining whole minutes costs KRW 1,000.

| Duration | Fee (KRW) |
| ---: | ---: |
| 30 min | 0 |
| 31 min | 1,000 |
| 60 min | 3,000 |
| 95 min | 7,000 |

The policy has no daily fee cap. Fees are calculated but not collected.

## 8. Testing and verification

### Automated tests

Run the complete suite from the repository root with JDK 21 and Docker Engine available:

```bash
./mvnw clean verify
```

The Compose application and development database do not need to be running. Testcontainers starts an isolated MySQL 8.4 instance with a separate `parkflow_test` database. The integration tests check the actual datasource before clearing test records; they do not reset the development database.

**Recorded regression result — December 24, 2026 (`./mvnw clean verify`)**

| Metric | Result |
| --- | ---: |
| Total executed tests | 447 |
| MySQL-backed integration tests (included in total) | 61 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Build | SUCCESS |

The build produced an executable Spring Boot JAR. These are observed test counts, not a code-coverage percentage or a performance benchmark.

| Verification area | Representative scenarios |
| --- | --- |
| Domain and validation | Plate format, space and session state transitions, parking fee boundaries |
| Service and persistence | Entry, lookup, history, exit, constraints and session ID generation |
| Allocation | Exact priority order across all 45 spaces, released-space reuse, full-capacity rejection |
| Administrative operations | Plate correction, cross-floor reallocation, active/completed deletion and authorization failures |
| Transactions and concurrency | Duplicate entry, competing requests for the last space, rollback, concurrent mutations and lock timeouts |
| REST API and client | HTTP status/DTO contracts, error translation, CLI navigation and bounded mutation recovery |
| Restart persistence | A separately initialized application context retains sessions, assignments and the ID counter |

MySQL-backed integration tests: [`ParkingPersistenceIntegrationTest.java`](src/test/java/com/parkflow/integration/ParkingPersistenceIntegrationTest.java).

### Manual Docker verification

The following scenarios were exercised during V3 development:

- Docker image build and non-root runtime configuration; application and MySQL startup.
- Actual HTTP connectivity using cURL, interactive CLI connectivity, administrator verification and detailed availability.
- Vehicle entry, exit and automatic allocation.
- Application restart and container recreation with the named database volume retained.
- Active and completed session persistence, space-state persistence and session ID counter continuity.
- Clean database initialization using a separate Compose project/volume, Flyway migration, and restoration of the existing development environment.

Automated tests are the primary regression mechanism. The CLI and cURL examples provide reproducible local HTTP verification without a separate Postman collection. The manual checks are not an exhaustive real-network test of every endpoint.

## 9. Project evolution

| Version | Main focus | State storage |
| --- | --- | --- |
| V1 | Console-based parking domain model and core business rules | In memory |
| V2 | REST API, HTTP client, interactive CLI and lot-scoped session IDs | In memory |
| V3 | Individual space allocation, MySQL persistence, transactional concurrency control, administration and reproducible Docker runtime | MySQL |

V3 retains the core entry, exit, history and fee behavior while replacing the transient state model with durable storage and individual assignments. The V2 contract is available at the `v2.0.0` Git tag. V3 adds fields to entry and session responses; compatibility with strict V2 clients is not guaranteed.

## 10. Repository structure

```text
ParkFlow/
├── src/main/java/com/parkflow/
│   ├── api/              # REST controllers, DTOs, client, auth and errors
│   ├── cli/              # Interactive terminal client
│   ├── config/           # Spring configuration
│   ├── domain/           # Parking domain model and fee policy
│   ├── persistence/      # JPA entities, IDs, mappers and repositories
│   ├── service/          # Transactional parking operations
│   └── validation/       # License plate rules
├── src/main/resources/
│   ├── application.properties
│   └── db/migration/     # Flyway schema and initial data
├── src/test/java/com/parkflow/
│                         # Domain, service, API, CLI and integration tests
├── docs/
│   ├── api/api-contract.md
│   └── deployment/docker.md
├── Dockerfile
├── compose.yaml
├── .env.example
└── pom.xml
```

## 11. Assumptions and limitations

- **Physical integration:** Logical assignments do not verify actual occupancy. Controlled space access and driver compliance are assumptions; hardware integration is out of scope.
- **Allocation quality:** Floor and space numbers are priority proxies, not measured distances. Real congestion reduction, search-time savings and optimal routing have not been established.
- **Scale:** One lot is seeded and used by the CLI. Composite identifiers support lot-scoped data, but multi-lot administration and large-scale throughput are not validated. Lot-level locking trades write concurrency for simpler consistency guarantees.
- **Security and privacy:** The shared key does not identify individual administrators or provide an audit trail. Public session and plate-history endpoints do not authenticate drivers. HTTP is unencrypted, and interceptor protection is limited to configured route namespaces. Production use requires stronger authentication, authorization, TLS and privacy controls.
- **Deletion and history:** Hard deletion removes records from session lookup and history without application-level restoration. Only the latest assignment within a session is retained; there is no intra-session reallocation audit trail or automated history retention policy.
- **Operations:** Docker Compose is intended for local execution, not production deployment. Backups, disaster recovery, high availability, observability infrastructure and production secret management are not included.
- **Functional scope:** No payment collection, runtime floor/space administration, manual target-space selection, or out-of-service space state is implemented.

Future improvements may include hardware-backed occupancy verification, stronger access control and auditability, distance-aware allocation, and workload-based performance evaluation.
