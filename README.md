# ParkFlow — Parking Management REST API & CLI

> **V3 Docker Deployment:** See the
> [Docker Deployment Guide](docs/deployment/docker.md)
> for containerized application startup, database configuration,
> CLI connectivity, and persistent storage.

**ParkFlow** is a Java parking-management application developed in two stages: a domain-focused, console-based **V1**, followed by a Spring Boot REST API and an interactive HTTP client in **V2**.

The project focuses on separating business rules from transport and user-interface concerns, managing parking-session state consistently, and verifying behavior through automated tests. It is a learning and portfolio project, **not a production parking or payment system**.

## Features

- **Parking availability:** View total, occupied, and available parking spaces.
- **Vehicle entry:** Create a session with a server-generated ID; reject invalid plates, duplicate active entries, and entries into a full lot.
- **Vehicle exit:** Close the active session associated with a plate number, release its space, and calculate elapsed time and fees.
- **Session lookup:** Retrieve active or completed sessions by lot and session ID.
- **Vehicle history:** Retrieve all sessions associated with a license plate in a lot.
- **Interactive CLI:** Access all five REST operations from a terminal-based menu.
- **Consistent API errors:** Return structured JSON errors for validation and business-rule failures.
- **Automated verification:** Cover domain behavior, service logic, REST endpoints, HTTP client behavior, CLI output, and connected workflows.

## Evolution: V1 to V2

| | V1 | V2 |
| --- | --- | --- |
| Interface | Console demonstration | REST API + interactive CLI |
| Business logic | Java domain model | Domain model behind a Spring service |
| Data storage | In memory | In memory |
| Identification | Vehicle-based operations | Lot-specific parking session IDs |
| Testing | JUnit domain regression tests | Domain, service, controller, client, CLI, and integration tests |

V2 reuses the core parking model rather than duplicating entry, exit, and fee calculations in the REST controller or CLI.

## Architecture

```mermaid
flowchart TD
    CLI[Interactive CLI / ConsoleController] --> Client[ParkingApiClient]
    Client -->|HTTP + JSON| Controller[ParkingRestController]
    Postman[Postman or other HTTP client] -->|HTTP + JSON| Controller
    Controller --> Service[ParkingService]
    Service --> Lot[ParkingLot]
    Lot --> Record[ParkingRecord / ParkingSessionSnapshot]
    Lot --> Vehicle[Vehicle / ParkingFloor]
```

**Responsibility boundaries**

| Component | Responsibility |
| --- | --- |
| `ConsoleController` | Display the menu, read input, and present API responses or failures. |
| `ParkingApiClient` | Build HTTP requests, serialize/deserialize JSON, and translate error responses into client exceptions. |
| `ParkingRestController` | Expose HTTP endpoints and map request/response DTOs. |
| `GlobalExceptionHandler` | Translate validation and domain exceptions into HTTP status codes and structured JSON errors. |
| `ParkingService` | Manage available parking lots and coordinate business operations. |
| `ParkingLot` | Enforce parking rules, manage sessions and capacity, and calculate fees. |
| `ParkingRecord` | Store an individual visit's entry time, optional exit time, and fee. |
| `ParkingConfig` | Supply a UTC `Clock` to the application. |

The server is authoritative for parking state and timestamps. The CLI is an HTTP client, **not a second implementation of the parking rules**.

### State management and design decisions

- The current server initializes **lot 1** with **3 floors × 15 spaces = 45 spaces**.
- Session IDs are generated within a parking lot. A session is identified by `(lot_id, session_id)`.
- Parking records are indexed by license plate for history and by session ID for direct lookup.
- Occupancy is derived from active records: a session without an exit timestamp is still parked. This avoids a separately maintained occupancy counter.
- `ParkingLot` synchronizes its main state-changing and state-reading operations. This is an in-process safeguard, not a claim of verified production-grade concurrency behavior.
- The application uses `Instant` and an injected `Clock`, allowing time-dependent domain behavior to be tested deterministically.

## Tech stack

| Area | Technology |
| --- | --- |
| Language | Java 21 |
| Web framework | Spring Boot 4.2.0 / Spring MVC |
| Build | Maven, Maven Wrapper |
| HTTP client | JDK `HttpClient` |
| JSON | Jackson (`JsonMapper`, snake_case DTO serialization) |
| Validation | Jakarta Bean Validation |
| Tests | JUnit 5, Spring Boot Test, MockMvc, Mockito, JDK `HttpServer` test fixtures |
| API verification | Postman |

**No database or Docker runtime is required for V2.** State is stored in memory, with no persistence across server restarts.

## Getting started

### Requirements

- JDK **21** (`java -version`)
- A terminal (macOS/Linux/WSL examples below; use `mvnw.cmd` on Windows)
- An internet connection on the first build if Maven dependencies are not cached

Clone the project and enter the repository:

```bash
git clone https://github.com/didcksgh/ParkFlow.git
cd ParkFlow
```

The `main` branch contains the completed V2 REST API, interactive CLI, and integration tests.

### 1. Build and test

```bash
./mvnw clean verify
```

This compiles the project, runs the tests, and packages the application. For a test-only run:

```bash
./mvnw clean test
```

### 2. Start the REST server

In **terminal A**, from the repository root:

```bash
./mvnw spring-boot:run
```

The default base URL is `http://localhost:8080`. Leave this terminal running while using the CLI or Postman.

Alternatively, after packaging, start the server using:

```bash
java -jar target/parkflow-1.0-SNAPSHOT.jar
```

### 3. Start the interactive CLI

In **terminal B**, from the same checkout:

```bash
./mvnw compile exec:java -Dexec.mainClass=com.parkflow.cli.ConsoleController
```

The CLI connects to `http://localhost:8080` and uses parking lot `1` by default. To connect to a different server URL:

```bash
./mvnw compile exec:java -Dexec.mainClass=com.parkflow.cli.ConsoleController -Dexec.args=http://localhost:8081
```

> The CLI command uses Maven's `exec:java` goal (Exec Maven Plugin). Maven may download this plugin the first time it runs, since it is not explicitly declared in `pom.xml`. The server must be running in a separate terminal.

CLI menu:

```text
1. View Available Parking Spaces
2. Enter Vehicle
3. Exit Vehicle
4. Search Parking Session
5. View Vehicle Parking History
0. Exit
```

**Example workflow:** choose `1` to check availability; choose `2` and enter `123가4567`; record the displayed session ID; choose `4` to inspect that session; choose `3` to exit the vehicle; then choose `5` to view its history. Select `0` to quit.

The CLI displays HTTP error codes and messages, reports connection failures, handles invalid numeric session IDs, and exits cleanly when input closes.

**Windows PowerShell:** use `mvnw.cmd` instead of `./mvnw`. For example, run `.\mvnw.cmd spring-boot:run` in terminal A and `.\mvnw.cmd compile exec:java "-Dexec.mainClass=com.parkflow.cli.ConsoleController"` in terminal B.

## REST API reference

**Base URL:** `http://localhost:8080`  
**Lot in the current configuration:** `1`  
**JSON naming convention:** `snake_case`  
**Request media type for POST:** `application/json`

| Method | Endpoint | Description | Success |
| --- | --- | --- | --- |
| `GET` | `/lots/{lot_id}/space/summary` | Parking-space summary | `200 OK` |
| `POST` | `/lots/{lot_id}/parking_sessions` | Vehicle entry; create session | `201 Created` |
| `POST` | `/lots/{lot_id}/parking_sessions/exit` | Vehicle exit by plate | `200 OK` |
| `GET` | `/lots/{lot_id}/parking_sessions/{session_id}` | Individual session | `200 OK` |
| `GET` | `/lots/{lot_id}/parking_sessions?plate_number={plate}` | Vehicle session history | `200 OK` |

### Request and response examples

**Parking-space summary**

```http
GET /lots/1/space/summary
```

```json
{
  "total_space_count": 45,
  "occupied_space_count": 0,
  "available_space_count": 45
}
```

**Vehicle entry**

```http
POST /lots/1/parking_sessions
Content-Type: application/json
```

```json
{ "plate_number": "123가4567" }
```

Example `201 Created` response (the session ID is generated at runtime):

```json
{
  "lot_id": 1,
  "session_id": 1
}
```

The response also includes a `Location` header such as `/lots/1/parking_sessions/1`.

**Vehicle exit**

```http
POST /lots/1/parking_sessions/exit
Content-Type: application/json
```

```json
{ "plate_number": "123가4567" }
```

Example `200 OK` response for a 95-minute stay:

```json
{
  "parking_duration_min": 95,
  "parking_fee_krw": 7000
}
```

**Session lookup**

```http
GET /lots/1/parking_sessions/1
```

```json
{
  "session_id": 1,
  "plate_number": "123가4567",
  "entry_time": "2026-11-05T10:00:00Z",
  "exit_time": null,
  "parking_fee_krw": null
}
```

After a successful exit, `exit_time` becomes a UTC timestamp and `parking_fee_krw` becomes a number (possibly `0`).

**Vehicle history**

```http
GET /lots/1/parking_sessions?plate_number=123%EA%B0%804567
```

Returns a JSON array of session objects, or `[]` if the plate has no history. URL-encode non-ASCII query values. The current implementation returns history in insertion order; consumers should not rely on this order because the published API contract does **not** guarantee ordering.

For the detailed API specification, see [`docs/api/api-contract.md`](docs/api/api-contract.md). The endpoint table above reflects the implemented V2 routes.

### Error handling

Business and validation errors follow this shape:

```json
{
  "error_code": "VEHICLE_ALREADY_PARKED",
  "msg": "Vehicle already parked: 123가4567"
}
```

| HTTP status | Example `error_code` | Meaning |
| --- | --- | --- |
| `400 Bad Request` | `PLATE_NUMBER_INVALID` | Invalid or missing plate number |
| `404 Not Found` | `PARKING_LOT_NOT_FOUND` | Unknown lot ID |
| `404 Not Found` | `PARKING_SESSION_NOT_FOUND` | Unknown session or no history for the requested exit |
| `409 Conflict` | `VEHICLE_ALREADY_PARKED` | Duplicate active entry |
| `409 Conflict` | `PARKING_LOT_FULL` | No available capacity |
| `409 Conflict` | `PARKING_SESSION_ALREADY_EXITED` | Exit attempted on an already-closed session |

For V2, license plates follow **2 or 3 ASCII digits + 1 supported Korean plate syllable + 4 ASCII digits** (e.g. `123가4567`). Only syllables listed in `LicensePlateRules` are accepted; the validation is format-based and does not verify a real registration.

## Parking fee policy

- The first **30 completed minutes** are free.
- Beyond that, charge **₩1,000 per started 10-minute block**.
- Fractional minutes are truncated before the fee calculation.

| Duration | Fee |
| --- | ---: |
| 30 min 59 sec | ₩0 |
| 31 min | ₩1,000 |
| 40 min 59 sec | ₩1,000 |
| 41 min | ₩2,000 |
| 95 min | ₩7,000 |

Fees are calculated when a vehicle exits; the application does not collect payments.

## Testing and verification

Run all tests:

```bash
./mvnw clean test
```

**Last verified full-suite result (2026-12-14, developer terminal): 98 tests, 0 failures, 0 errors, 0 skipped.** The merged `main` branch contains the six `ParkingFlowIntegrationTest` scenarios. The count may change as development continues.

| Test layer | Focus |
| --- | --- |
| Domain (`ParkingLotTest`, `ParkingRecordTest`, `LicensePlateRulesTest`) | Parking rules, records, fee boundaries, validation |
| Service (`ParkingServiceTest`) | Lot lookup and service coordination |
| REST controller (`ParkingRestControllerTest`) | HTTP mapping and error contracts with mocked service dependencies |
| HTTP client (`ParkingApiClientTest`) | HTTP request/response handling against a local test HTTP server |
| CLI (`ConsoleControllerTest`) | Menu behavior, displayed responses, invalid inputs, EOF |
| Integration (`ParkingFlowIntegrationTest`) | Real Spring beans wired through MockMvc; state changes across requests |

The six integration scenarios exercise initial availability, a successful entry/exit cycle, session updates and history, duplicate entry rejection with unchanged state, exit of a non-parked vehicle with unchanged state, and invalid-plate rejection with unchanged state. `@DirtiesContext` isolates in-memory state between those scenarios.

**Postman verification:** The five V2 endpoints were manually exercised against the running server, including entry, active-session lookup, exit, completed-session lookup, and history. This is manual API verification, not a claim of an automated Postman/Newman suite.

### Reproduce the core API workflow

With the server running, the following commands use `curl` (and require no database):

```bash
# 1. Availability
curl -i http://localhost:8080/lots/1/space/summary

# 2. Entry — save the session_id and Location from the response
curl -i -X POST http://localhost:8080/lots/1/parking_sessions \
  -H 'Content-Type: application/json' \
  -d '{"plate_number":"123가4567"}'

# 3. Session lookup — replace 1 with your returned session_id
curl -i http://localhost:8080/lots/1/parking_sessions/1

# 4. Exit
curl -i -X POST http://localhost:8080/lots/1/parking_sessions/exit \
  -H 'Content-Type: application/json' \
  -d '{"plate_number":"123가4567"}'

# 5. History (curl URL-encodes the plate number)
curl -i -G 'http://localhost:8080/lots/1/parking_sessions' \
  --data-urlencode 'plate_number=123가4567'
```

To repeat the workflow from a clean initial state, restart the server; its current state is in memory.

## Repository structure

```text
ParkFlow/
├── docs/api/
│   └── api-contract.md
├── src/main/
│   ├── java/com/parkflow/
│   │   ├── ParkFlowApplication.java
│   │   ├── api/
│   │   │   ├── client/ParkingApiClient.java
│   │   │   ├── controller/ParkingRestController.java
│   │   │   ├── dto/
│   │   │   └── exception/
│   │   ├── cli/ConsoleController.java
│   │   ├── config/ParkingConfig.java
│   │   ├── domain/
│   │   ├── exception/
│   │   ├── service/ParkingService.java
│   │   └── validation/LicensePlateRules.java
│   └── resources/application.properties
├── src/test/java/com/parkflow/
│   ├── api/
│   ├── cli/
│   ├── domain/
│   ├── integration/ParkingFlowIntegrationTest.java
│   ├── service/
│   └── validation/
├── pom.xml
└── mvnw
```

## Scope and limitations

- **In-memory persistence only:** Sessions and ID counters reset when the server restarts.
- **Single configured lot:** The current REST application initializes lot `1` with 45 spaces; it does not expose lot-creation or capacity-configuration endpoints.
- **No individual-space assignment:** Capacity is tracked, but vehicles are not allocated numbered parking spots.
- **No payment processing:** Fees are computed on exit without transactions or payment state.
- **Concurrency not fully validated:** The in-memory `ParkingLot` synchronizes core methods, but the project does not claim thorough concurrent-load or multi-instance correctness testing.
- **Not production-hardened:** Authentication, authorization, persistence, monitoring, and deployment infrastructure are outside the current V2 scope.

## Engineering takeaways

This project demonstrates the transition from a Java domain model to a layered HTTP application: keeping business invariants in one place, exposing them through DTO-based REST endpoints, building an independent CLI client, using `Clock` for deterministic time tests, and verifying both successful workflows and rejection paths without corrupting in-memory state.
