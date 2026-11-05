# ParkFlow

**ParkFlow** is a Java-based parking management application built to practice object-oriented design, state management, and automated testing. It manages parking capacity across floors, vehicle entry and exit, visit histories, and time-based parking fees.

The current version is a **console-based, in-memory application**. It is a learning project rather than a production-ready parking service.

## Features

- **Floor capacity management:** Configure and update the number of parking spaces on each floor. Capacity changes are allowed only when no vehicles are parked.
- **Vehicle entry:** Register a vehicle by license plate, reject an active duplicate entry, and prevent entry when the lot is full.
- **Vehicle exit:** Validate an active parking session, record the exit time, and free the occupied capacity.
- **Parking history:** Preserve multiple entry/exit records for each vehicle.
- **Availability and lookup:** Check whether a vehicle is currently parked, count available spaces, and list parked vehicles.
- **Parking fees:** Calculate fees from the elapsed parking duration using a policy defined in code.
- **Automated tests:** Use JUnit to verify normal operations, errors, state transitions, and fee boundaries.

## Parking Fee Policy

| Rule | Value |
| --- | --- |
| Grace period | First 30 minutes are free |
| Additional charge | ₩1,000 per 10-minute block after the grace period |
| Partial 10-minute blocks | Rounded up to the next block |
| Seconds | Discarded when converting total duration to completed minutes |

Examples:

| Parking duration | Fee |
| --- | ---: |
| 30 min 59 sec | ₩0 |
| 31 min | ₩1,000 |
| 40 min 59 sec | ₩1,000 |
| 41 min | ₩2,000 |
| 51 min | ₩3,000 |

Entry and exit timestamps are stored as `Instant` values. `Clock` is supplied to operations so tests can control time without waiting in real time.

## Design

| Class | Responsibility |
| --- | --- |
| `ParkingLot` | Coordinate entry/exit, capacity rules, availability, and fee calculation |
| `ParkingFloor` | Represent an individual floor and its capacity |
| `Vehicle` | Identify a vehicle by its license plate |
| `ParkingRecord` | Store one visit's entry and exit timestamps |
| `Main` | Demonstrate the application workflow |

Parking history is kept in a `Map<String, List<ParkingRecord>>`, keyed by license plate. A vehicle is considered **currently parked** when its latest record has no exit timestamp (`out == null`).

This is the single source of truth for parking occupancy; a separate set or counter of active vehicles is not maintained.

**Trade-off:** Looking up a specific vehicle is O(1) on average with `HashMap`, while counting available spaces requires checking the latest record for each vehicle with history: O(N), where N is the number of distinct recorded license plates. This favors simple, consistent state management over optimizing for large histories.

## Requirements

- Java 21
- Maven Wrapper (included in the project)

## Run Tests

From the repository root:

```bash
./mvnw test
```

On Windows:

```powershell
.\mvnw.cmd test
```

The JUnit suite covers vehicle entry and exit, full-capacity rejection, invalid exit times, re-entry, fee boundaries using parameterized tests, and floor-capacity validation.

**Latest reported test result: 20 executions, 0 failures, 0 errors.**

## Project Structure

```text
src/
├── main/java/com/parkflow/
│   ├── Main.java
│   ├── ParkingLot.java
│   ├── ParkingFloor.java
│   ├── ParkingRecord.java
│   └── Vehicle.java
└── test/java/com/parkflow/
    └── ParkingLotTest.java
```

## Scope and Limitations

- All data is stored **in memory** and is not persisted between runs.
- Capacity is tracked by floor, but individual parking spaces are **not** assigned to vehicles.
- Parking fees are calculated on exit; payment processing is **not** implemented.
- The current design does not handle concurrent entry/exit operations.
- `Main` demonstrates usage; there is no interactive command-line menu or REST API in V1.

## What I Learned

This project was used to practice:

- Separating responsibilities across Java classes
- Choosing collections based on access patterns and consistency requirements
- Keeping state changes behind validation rules
- Replacing duplicated occupancy state with one authoritative record model
- Testing behavior with JUnit, `Clock.fixed()`, and parameterized boundary cases
- Refactoring internal implementation while preserving behavior through regression tests
