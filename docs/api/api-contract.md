# ParkFlow V3 — REST API Contract

**Status:** V3 implementation complete; final delivery verification in progress  
**Version:** V3 — Parking Space Allocation & Management  
**Tracking issue:** [#10 — Define Requirements and API Contract](https://github.com/didcksgh/ParkFlow/issues/10)  
**Final verification issue:** [#17 — Integration Testing, Allocation Simulation and Documentation](https://github.com/didcksgh/ParkFlow/issues/17)  
**Base URL (local development):** `http://localhost:8080`  
**Media type:** `application/json` for requests and responses with JSON bodies

> This document specifies the implemented V3 REST API,
> administrator CLI workflows, persistence guarantees,
> and client recovery policies.
>
> The V2 contract remains available in
> `docs/api/api-contract.md` at Git tag `v2.0.0`.
>
> ParkFlow V3 is a reproducible, allocation-focused backend
> prototype intended for trusted local environments.
> It is not a production parking-control or payment system.

## 1. Problem definition and objective

In a free-choice parking facility, drivers may need to search multiple aisles or floors to find an available parking space. During periods of high utilization, this additional movement can contribute to internal congestion.

ParkFlow V3 addresses this problem by assigning an individual parking space at vehicle entry using a deterministic priority-based allocation policy. The server manages parking sessions and logical space assignments, prevents conflicting allocations, and returns the assigned location to the driver through the CLI.

The objective is to reduce unnecessary parking-space searches while maintaining consistent and durable parking state. The V3 policy is a proximity heuristic based on floor and space numbering; it does not calculate actual driving distances or guarantee reduced real-world congestion. Any claimed efficiency improvement must be supported by a documented experiment or simulation.

## 2. Scope and assumptions

### 2.1 In scope

- One configured parking lot (`lot_id = 1`), initially containing three basement floors (B1–B3) with 15 spaces each (45 total).
- Individual parking space identification, logical state management and automatic allocation.
- Public lot-level availability queries and administrator-only floor-level and individual-space availability queries.
- Vehicle entry, exit, individual session lookup and plate-based session history.
- Administrative plate correction, automatic space reallocation and hard deletion of active or completed sessions.
- Shared admin key validation on the server and a separate CLI administrator menu.
- MySQL persistence using Spring Data JPA, transactional state changes and concurrency control.
- Docker-based local runtime, automated verification and updated documentation.
- Optional reproducible allocation simulation; it is not a prerequisite for milestone completion.

### 2.2 Assumptions

- Floor numbers are positive integers representing basement depth: `1` means B1, `2` means B2, and so on. Lower floor and space numbers represent higher allocation priority, not measured distance.
- The initial configuration is 3 × 15, but the model and read APIs should not require every floor to have the same capacity or the CLI to hard-code the number of floors.
- The prototype assumes that individually controlled physical barriers and driver compliance prevent use of unassigned spaces. No barrier control, sensors or physical occupancy verification are implemented.
- `OCCUPIED` means logically assigned to an active session, even if the vehicle has not yet reached the space. `AVAILABLE` means eligible for assignment.
- The server is authoritative for timestamps, assignment and session state. A prior availability response is informational and does not reserve a space.
- Parking fees are calculated, not collected. The V2 fee policy remains unchanged.
- HTTP and shared-key authentication are intended for a trusted local development environment only.

### 2.3 Out of scope

- Multiple-lot administration and runtime creation, deletion or renumbering of floors/spaces.
- Physical barrier/sensor integration and actual driving-route calculation.
- `OUT_OF_SERVICE`, graph-based or measured-distance allocation, congestion-aware/AI optimization.
- Manual target-space selection and intra-session allocation history.
- Entry/exit timestamp correction, payment processing, soft deletion, audit logging and session restoration.
- Automatic history retention limits, archiving and pagination.
- Aggregate snapshot endpoint, WebSocket/SSE synchronization, idempotency keys and general automatic fault recovery.
- User accounts, JWT, OAuth, RBAC and production security infrastructure.

## 3. Resource identification and conventions

### 3.1 Identifiers

| Field | Java type | Rules |
| --- | --- | --- |
| `lot_id` | `int` | Positive; only lot 1 is configured initially. |
| `session_id` | `long` | Positive; server-generated; unique within a lot; never reused after hard deletion or restart. |
| `space_id` | `int` | Positive; surrogate identifier unique within a lot; stable across restarts. |
| `floor_number` | `int` | Positive; identifies a floor within a lot. |
| `space_number` | `int` | Positive; identifies a space within a floor. |
| `plate_number` | `String` | Validated according to the existing V2 license plate rules. |

A session is identified by `(lot_id, session_id)`. A physical space is identified by the composite primary key `(lot_id, space_id)` and has a unique business location `(lot_id, floor_number, space_number)`. Floors use `(lot_id, floor_number)`. Foreign keys enforce same-lot references. The durable `parking_lot.next_session_id` counter is incremented within the entry transaction and is not decremented on deletion.

The CLI derives a display label such as `B2-03` from `floor_number` and `space_number`. The API does not return a formatted label, and the client must not derive location from `space_id`.

### 3.2 JSON and validation conventions

- JSON property names use `snake_case`; Java fields use `camelCase`.
- JSON bodies use `Content-Type: application/json`; clients may request JSON with `Accept: application/json`.
- The existing V2 plate validator accepts 2 or 3 ASCII digits, one supported Korean plate syllable and 4 ASCII digits, without whitespace (e.g., `123가4567`). The existing supported-syllable rules remain authoritative; this is not registration verification.
- Server-generated timestamps use ISO 8601 UTC strings and Java `Instant`.
- Active sessions have `exit_time = null` and `parking_fee_krw = null`. Completed sessions have non-null values for both. A fee of zero is a calculated fee, not a missing fee.
- Required request fields must be present and valid. Clients cannot write server-owned identifiers, timestamps, fees, space states or allocation references through the plate correction API.
- Example identifiers are illustrative; their numerical values do not prescribe an ID-generation algorithm.
- A `204 No Content` response has no response body. The client must not attempt JSON deserialization for it.

## 4. Business invariants

The following are required observable guarantees. Phases 3–5 implement them using MySQL constraints, transactional service methods and server-side authentication.

| ID | Invariant |
| --- | --- |
| INV-01 | A plate number has at most one active session in a lot. |
| INV-02 | A parking space is assigned to at most one active session at a time. |
| INV-03 | Every active session references exactly one space belonging to the same lot. |
| INV-04 | Active session count never exceeds the configured capacity (45 for the initial lot). |
| INV-05 | Successful exit completes the session and releases its assigned space. |
| INV-06 | Hard deletion of an active session releases its assigned space. |
| INV-07 | Hard deletion of a completed session does not change any current assignment. |
| INV-08 | Successful reallocation replaces the active assignment and releases the previous space atomically; it does not change the total occupied-space count. |
| INV-09 | Rejected or rolled-back mutations leave the previous committed business state unchanged. A lost response does not imply rollback. |
| INV-10 | Sessions, stable identifiers and current assignments survive normal application restarts. |
| INV-11 | Every administrative operation, including detailed availability reads and mutations, requires a valid server-verified admin key. Unauthorized requests disclose no protected availability data and perform no mutation. |
| INV-12 | Total space count equals available plus occupied space count; all counts are nonnegative. |
| INV-13 | Allocation never depends on a prior client availability query. |
| INV-14 | Candidate selection, assignment and session creation form one concurrency-controlled atomic operation. |
| INV-15 | Allocation chooses the highest-priority eligible space at the operation's effective allocation point. |
| INV-16 | Each individual availability response is internally consistent. Separate HTTP requests need not represent the same snapshot. |
| INV-17 | Completed sessions retain their last assigned space; historical references do not occupy a space. |
| INV-18 | Session IDs are not reused, including after hard deletion. |

The logical state of a space is `OCCUPIED` if and only if an active session owns its assignment; otherwise it is `AVAILABLE`. The implementation derives this state from `parking_session.exit_time IS NULL`; there is no independently stored mutable space-state column.

### 4.1 Allocation policy

On entry, the server validates the lot and plate, rejects an existing active session for that plate, and selects an eligible available space ordered by:

1. `floor_number` ascending.
2. `space_number` ascending within the floor.

For the initial configuration, B1-01 has the highest priority and B3-15 the lowest. A space is eligible only when available in the requested lot. If no eligible space exists, the entry fails without creating a session.

The same policy is reused for administrative automatic reallocation, excluding the currently assigned space (which is already occupied by the active session). The repository selects the first available space in floor/space order using a `NOT EXISTS` active-session query. Selection and mutations use the common lot lock described in Section 4.3. Successful mutation responses are returned after the service transaction commits.

### 4.2 State transitions

| Operation | Previous space | New space | Session effect |
| --- | --- | --- | --- |
| Entry | — | `AVAILABLE → OCCUPIED` | Create active session |
| Exit | `OCCUPIED → AVAILABLE` | — | Complete; retain last space reference |
| Reallocation | `OCCUPIED → AVAILABLE` | `AVAILABLE → OCCUPIED` | Replace space reference; keep session ID and entry time |
| Delete active session | `OCCUPIED → AVAILABLE` | — | Hard delete |
| Delete completed session | No change | — | Hard delete |
| Correct plate | No change | — | Replace plate only |

All listed changes in a mutation are atomic. There is no independent public API that sets a space's state directly.

### 4.3 Persistence and transaction policy

- MySQL 8.4 / InnoDB, initialized by Flyway, is the authoritative store. Hibernate validates the schema rather than creating or updating it.
- Active plate and space uniqueness are enforced by virtual generated columns `active_plate_number` and `active_space_id`, with unique constraints scoped to `lot_id`. Completed sessions produce NULL values in these columns, permitting historical reuse.
- Composite foreign keys enforce valid lot/floor/space relationships. CHECK constraints enforce positive identifiers, plate length, nonnegative fees, exit chronology and consistent exit/fee nullability. Full plate-format validation is enforced in the application, not by the database length constraint alone.
- All five mutations (entry, exit, plate correction, reallocation and deletion) use `READ_COMMITTED` and acquire a `PESSIMISTIC_WRITE` lock on the requested `parking_lot` row before reading or changing parking state. This serializes those application writes per lot; pure input validation may run first.
- Read-only parking queries use `REPEATABLE_READ` for consistency within an individual service transaction. Separate requests need not share a snapshot.
- Hibernate/JDBC timestamps use UTC; session timestamps are stored as `TIMESTAMP(6)`.
- The configured InnoDB row-lock wait timeout is 5 seconds per connection. It is not a total HTTP request deadline. Handled pessimistic-lock failures return `503 PARKING_LOT_BUSY` (Section 9.2); the server does not automatically replay the mutation.


## 5. Endpoint catalog

Public means no admin key is required by this prototype, not that the application is intended for Internet exposure. Admin means a valid admin key is required on every request. Public entry, session and history responses expose only `floor_number` and `space_number` as assignment information, directly on their response DTOs. They do not expose `space_id` or `current_state`. Detailed availability reads and administrative mutations are protected by the server (Section 8).

| Method | Endpoint | Success | Access |
| --- | --- | --- | --- |
| GET | `/lots/{lot_id}/space/summary` | 200 | Public |
| GET | `/lots/{lot_id}/floors` | 200 | Admin |
| GET | `/lots/{lot_id}/floors/{floor_number}/spaces` | 200 | Admin |
| POST | `/lots/{lot_id}/parking_sessions` | 201 | Public |
| POST | `/lots/{lot_id}/parking_sessions/exit` | 200 | Public |
| GET | `/lots/{lot_id}/parking_sessions/{session_id}` | 200 | Public |
| GET | `/lots/{lot_id}/parking_sessions?plate_number={plate_number}` | 200 | Public |
| PATCH | `/lots/{lot_id}/parking_sessions/{session_id}` | 200 | Admin |
| POST | `/lots/{lot_id}/parking_sessions/{session_id}/reallocate` | 200 | Admin |
| DELETE | `/lots/{lot_id}/parking_sessions/{session_id}` | 204 | Admin |
| GET | `/admin/auth/verify` | 204 | Admin |

Path parameters `lot_id`, `session_id` and
`floor_number` represent positive integer identifiers.

Clients must provide valid identifiers within their
supported numeric ranges. Nonexistent numeric identifiers
are handled through resource lookup, while malformed or
out-of-range values may produce framework-level errors.

Endpoints without a documented request body require none.
Admin requests use `Authorization: Bearer <admin_key>`
(Section 8).

## 6. Public API specifications

### 6.1 Get lot availability summary

**GET** `/lots/{lot_id}/space/summary`

No request body or query parameters.

**200 OK — `SpaceSummaryResponse`**

```json
{
  "total_space_count": 45,
  "occupied_space_count": 10,
  "available_space_count": 35
}
```

- Returns aggregate counts for the requested lot.
- A full lot returns `200 OK` with zero available spaces.
- This request does not reserve a space.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |

### 6.2 Create parking session (vehicle entry)

**POST** `/lots/{lot_id}/parking_sessions`

**Request — `VehicleEntryRequest`**

```json
{
  "plate_number": "123가4567"
}
```

**201 Created — `VehicleEntryResponse`**

`Location: /lots/1/parking_sessions/130`

```json
{
  "lot_id": 1,
  "session_id": 130,
  "floor_number": 2,
  "space_number": 3
}
```

- Creates a new visit with a new server-generated session ID and entry timestamp.
- The client supplies only the plate number; the server determines the assignment.
- The highest-priority eligible space is selected and assigned atomically with session creation. The example assumes all earlier-priority spaces are unavailable.
- A plate may have many completed sessions but no more than one active session within the lot.
- A failed or rejected entry creates no session and consumes no space.
- Successful response includes a `Location` header identifying the newly created session.
- `floor_number` and `space_number` identify the space assigned by this successful entry. They describe the operation result, not a guarantee that a later operation has not changed the assignment by the time the response is received. Neither `space_id` nor `current_state` is included.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 400 | `PLATE_NUMBER_INVALID` | Missing or invalid plate. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 409 | `VEHICLE_ALREADY_PARKED` | Plate already has an active session. |
| 409 | `PARKING_LOT_FULL` | No available space. |
| 503 | `PARKING_LOT_BUSY` | Handled database lock failure or lock wait timeout. |

### 6.3 Complete parking session (vehicle exit)

**POST** `/lots/{lot_id}/parking_sessions/exit`

**Request — `VehicleExitRequest`**

```json
{
  "plate_number": "123가4567"
}
```

**200 OK — `VehicleExitResponse`**

```json
{
  "parking_duration_min": 95,
  "parking_fee_krw": 7000
}
```

- The server resolves the active session for the plate in the requested lot.
- It records the server-generated exit time, calculates duration and fee, completes the session and releases the assigned space atomically.
- The completed session retains its last space reference for subsequent lookup and history.
- The response preserves V2's shape: the released space is not included because the exiting driver does not require that information.
- If no active session exists but completed history exists, return `PARKING_SESSION_ALREADY_EXITED`; if no history exists, return `PARKING_SESSION_NOT_FOUND`.
- A repeated exit must not modify an already completed session's exit timestamp or fee. However, an exit request identifies a plate, not a specific visit: automatic replay could affect a newer active visit. No automatic POST retry is defined.

**Fee policy (unchanged):** elapsed time is truncated to whole minutes; the first 30 completed minutes are free; thereafter KRW 1,000 is charged for each started 10-minute block of the remaining whole minutes. A 95-minute stay costs KRW 7,000. Payment is outside scope.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 400 | `PLATE_NUMBER_INVALID` | Missing or invalid plate. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 | `PARKING_SESSION_NOT_FOUND` | No history exists for the plate. |
| 409 | `PARKING_SESSION_ALREADY_EXITED` | History exists but no active session exists. |
| 503 | `PARKING_LOT_BUSY` | Handled database lock failure or lock wait timeout. |

### 6.4 Get one parking session

**GET** `/lots/{lot_id}/parking_sessions/{session_id}`

No request body or query parameters.

**200 OK — `ParkingSessionResponse`**

Active session:

```json
{
  "session_id": 130,
  "plate_number": "123가4567",
  "entry_time": "2026-12-14T00:00:00Z",
  "exit_time": null,
  "parking_fee_krw": null,
  "floor_number": 2,
  "space_number": 3
}
```

Completed session (last assigned location retained):

```json
{
  "session_id": 130,
  "plate_number": "123가4567",
  "entry_time": "2026-12-14T00:00:00Z",
  "exit_time": "2026-12-14T01:00:00Z",
  "parking_fee_krw": 3000,
  "floor_number": 2,
  "space_number": 3
}
```

- Returns the specified session, not necessarily the latest visit for the plate.
- For an active session, `floor_number` and `space_number` identify its assignment at the response read point; for a completed session, they identify its last assignment.
- The response does not include `space_id` or `current_state`. A completed session may refer to a location subsequently assigned to another vehicle; the historical reference does not establish present availability.
- Session activity is determined by `exit_time`: null means active; non-null means completed.
- Only the latest assignment within a single session is retained. All visits remain in history unless explicitly hard-deleted.
- A hard-deleted session is no longer retrievable.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 | `PARKING_SESSION_NOT_FOUND` | Session does not exist in the lot. |

### 6.5 Get parking session history by plate

**GET** `/lots/{lot_id}/parking_sessions?plate_number={plate_number}`

Required query parameter: `plate_number` (`String`, V2 plate validation applies). URL-encode non-ASCII characters when sending the request. No request body.

**200 OK — `List<ParkingSessionResponse>`**

```json
[
  {
    "session_id": 130,
    "plate_number": "123가4567",
    "entry_time": "2026-12-14T00:00:00Z",
    "exit_time": null,
    "parking_fee_krw": null,
    "floor_number": 2,
    "space_number": 3
  },
  {
    "session_id": 101,
    "plate_number": "123가4567",
    "entry_time": "2026-12-12T09:00:00Z",
    "exit_time": "2026-12-12T10:00:00Z",
    "parking_fee_krw": 3000,
    "floor_number": 1,
    "space_number": 3
  }
]
```

If no sessions match, return `200 OK` with `[]`.

- Returns all retained visits matching the current stored plate in the requested lot. An administrative plate correction changes which plate history contains the corrected session.
- Hard-deleted sessions do not appear in results.
- Every session contains its current or last assigned location through the top-level `floor_number` and `space_number` fields; intermediate reallocation history is not stored.
- As with individual session lookup, neither `space_id` nor `current_state` is returned. Session activity is determined by `exit_time`.
- Results are ordered by `entry_time` descending, then `session_id` descending for ties. The first item is the latest entry in the returned history; determine active status using `exit_time`.
- No per-plate retention cap or pagination is introduced in V3.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 400 | `PLATE_NUMBER_INVALID` | Missing or invalid query parameter. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |

## 7. Administrative API specifications

Every request in this section, including detailed availability reads, requires a valid `Authorization: Bearer <admin_key>` header. Successful authentication at menu entry does not authorize future requests by itself. Protected responses use `Cache-Control: no-store`; invalid credentials return `401 ADMIN_KEY_INVALID` with `WWW-Authenticate: Bearer` and no protected data. Authentication runs before the controller, including request-body validation.

### 7.1 Get floor availability summaries

**GET** `/lots/{lot_id}/floors`

No request body or query parameters.

**Required header:** `Authorization: Bearer <admin_key>`.

**200 OK — `List<FloorSummaryResponse>`**

```json
[
  {
    "floor_number": 1,
    "space_summary": {
      "total_space_count": 15,
      "occupied_space_count": 10,
      "available_space_count": 5
    }
  },
  {
    "floor_number": 2,
    "space_summary": {
      "total_space_count": 15,
      "occupied_space_count": 0,
      "available_space_count": 15
    }
  },
  {
    "floor_number": 3,
    "space_summary": {
      "total_space_count": 15,
      "occupied_space_count": 0,
      "available_space_count": 15
    }
  }
]
```

- Returns all configured floors in ascending `floor_number` order, including full floors.
- Each floor embeds the existing `SpaceSummaryResponse` DTO; each floor may have a different configured capacity.
- The returned floor summaries reflect one internally consistent read, but may differ from a separate lot summary request if intervening mutations occur.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 401 | `ADMIN_KEY_INVALID` | Missing, malformed or invalid credentials. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |

### 7.2 Get individual spaces on a floor

**GET** `/lots/{lot_id}/floors/{floor_number}/spaces`

No request body or query parameters.

**Required header:** `Authorization: Bearer <admin_key>`.

**200 OK — `List<ParkingSpaceResponse>`**

Example excerpt for floor 2 (the actual response contains all configured spaces on that floor):

```json
[
  {
    "space_id": 16,
    "floor_number": 2,
    "space_number": 1,
    "current_state": "AVAILABLE"
  },
  {
    "space_id": 17,
    "floor_number": 2,
    "space_number": 2,
    "current_state": "OCCUPIED"
  },
  {
    "space_id": 18,
    "floor_number": 2,
    "space_number": 3,
    "current_state": "AVAILABLE"
  }
]
```

- Returns all spaces on the specified floor, sorted by ascending `space_number`.
- `floor_number` remains in every DTO so the same independently meaningful `ParkingSpaceResponse` can be reused across APIs.
- A full floor still returns `200 OK` with all its spaces. An existing floor with no configured spaces returns `200 OK` with `[]`; a nonexistent floor returns `404 PARKING_FLOOR_NOT_FOUND`.
- `current_state` represents logical allocation state at the read point, not physical occupancy.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 401 | `ADMIN_KEY_INVALID` | Missing, malformed or invalid credentials. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 | `PARKING_FLOOR_NOT_FOUND` | Floor does not exist in the specified lot. |

### 7.3 Correct a session's license plate

**PATCH** `/lots/{lot_id}/parking_sessions/{session_id}`

**Request — `UpdateLicensePlateRequest`**

```json
{
  "plate_number": "456나7890"
}
```

**200 OK — `ParkingSessionResponse`**

```json
{
  "session_id": 130,
  "plate_number": "456나7890",
  "entry_time": "2026-12-14T00:00:00Z",
  "exit_time": null,
  "parking_fee_krw": null,
  "floor_number": 2,
  "space_number": 3
}
```

- Both active and completed sessions may be corrected.
- Only `plate_number` is writable. The new plate must satisfy the existing validation rules.
- An active session cannot be changed to a plate already belonging to another active session in the same lot.
- A completed session may be changed to a plate that has other completed or active sessions; historical duplication does not violate active uniqueness.
- Setting the same plate again succeeds with `200 OK` and no business-state change.
- Session ID, timestamps, fees and space assignment remain unchanged. The response uses the same flattened location fields as individual session lookup.
- Validation of active uniqueness and the update must be atomic and safe against concurrent entry or correction.
- This particular PATCH is idempotent in its intended effect when repeated against the same resource without intervening conflicting operations. PATCH as an HTTP method is not inherently idempotent.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 400 | `PLATE_NUMBER_INVALID` | Missing or invalid plate. |
| 401 | `ADMIN_KEY_INVALID` | Missing or invalid credentials. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 | `PARKING_SESSION_NOT_FOUND` | Session does not exist. |
| 409 | `VEHICLE_ALREADY_PARKED` | Active target session would conflict with another active session's plate. |
| 503 | `PARKING_LOT_BUSY` | Handled database lock failure or lock wait timeout. |

### 7.4 Automatically reallocate a parking space

**POST** `/lots/{lot_id}/parking_sessions/{session_id}/reallocate`

No request body or query parameters. The administrator does not choose the target space.

**200 OK — `ParkingSpaceResponse`**

```json
{
  "space_id": 7,
  "floor_number": 1,
  "space_number": 7,
  "current_state": "OCCUPIED"
}
```

- Only active sessions can be reallocated.
- Select the highest-priority available space in the same lot, excluding the current space.
- Atomically establish the new assignment, replace the session's space reference and release the original space.
- Keep session ID, plate number and entry timestamp unchanged. The operation does not complete the session or calculate a new fee.
- Occupied-space count remains unchanged by the reallocation itself.
- If no alternative space is available, reject the request with no change to the original assignment.
- Return only the newly assigned space, using the common DTO.
- This is a non-idempotent operation. Every accepted request is a distinct reallocation; repeating it may move the session again, including back to a previously released space.
- The CLI must not automatically resend this POST after an ambiguous network failure; follow Section 10.2.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 401 | `ADMIN_KEY_INVALID` | Missing or invalid credentials. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 | `PARKING_SESSION_NOT_FOUND` | Session does not exist. |
| 409 | `PARKING_SESSION_ALREADY_EXITED` | Session is completed. |
| 409 | `PARKING_LOT_FULL` | No alternative available space under the V3 two-state model. |
| 503 | `PARKING_LOT_BUSY` | Handled database lock failure or lock wait timeout. |

### 7.5 Delete a parking session

**DELETE** `/lots/{lot_id}/parking_sessions/{session_id}`

No request body or query parameters.

**204 No Content** — empty body.

- Active and completed sessions may be hard-deleted.
- For an active session, delete its record and release its assigned space as one atomic operation.
- For a completed session, delete only its record; do not release or otherwise modify the referenced space, which may belong to another active session.
- Do not calculate a fee or synthesize an exit event when deleting an erroneous active session.
- Deleted records are absent from individual lookups and vehicle history; application-level restoration is not supported.
- The deleted session ID must never be allocated to another visit.
- A repeated deletion of an already absent session returns `404 PARKING_SESSION_NOT_FOUND`. This remains idempotent: the intended resource state is absent, even if response codes differ.
- Network failure recovery follows Section 10.3.

| HTTP status | Error code | Condition |
| --- | --- | --- |
| 401 | `ADMIN_KEY_INVALID` | Missing or invalid credentials. |
| 404 | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 | `PARKING_SESSION_NOT_FOUND` | Session does not exist. |
| 503 | `PARKING_LOT_BUSY` | Handled database lock failure or lock wait timeout. |

## 8. Administrator authentication

### 8.1 Verify admin key

**GET** `/admin/auth/verify`

No request body or query parameters.

```http
GET /admin/auth/verify HTTP/1.1
Host: localhost:8080
Authorization: Bearer <admin_key>
```

**Valid key:**

```http
HTTP/1.1 204 No Content
Cache-Control: no-store
```

**Missing, malformed or invalid key:**

```http
HTTP/1.1 401 Unauthorized
WWW-Authenticate: Bearer
Cache-Control: no-store
Content-Type: application/json
```

```json
{
  "error_code": "ADMIN_KEY_INVALID",
  "msg": "Invalid or missing admin key."
}
```

This endpoint checks the supplied shared secret against the server-configured key. It does not issue a token, create a login session, modify parking data or establish lasting authorization.

### 8.2 Security rules

- Configure the shared secret through server environment variable `ADMIN_KEY`; do not commit a real key or provide an insecure default.
- `parkflow.admin.key=${ADMIN_KEY:}` maps the environment variable into Spring configuration. A missing, empty or whitespace-only configured key causes startup to fail (fail-fast); the server does not start with administrative access disabled.
- The CLI sends the secret using `Authorization: Bearer <admin_key>` for menu verification and every administrative request, including floor summaries, individual-space listings, refreshes of those views and a DELETE retry.
- `AdminWebConfig` registers `AdminKeyInterceptor` on `/lots/**` and `/admin/**`. The interceptor matches the HTTP method and Spring MVC's best-matching route pattern against the five public operations in Section 5. All other requests handled by the interceptor require authentication; a missing matching pattern is not public. This is default-deny within the configured interceptor scope, not global application-wide authorization.
- All protected endpoints validate the header independently before controller execution. Invalid credentials return `401 ADMIN_KEY_INVALID` and `WWW-Authenticate: Bearer` before protected data is returned or mutations run. The Bearer scheme is case-insensitive; the supplied key is compared exactly using `MessageDigest.isEqual()` on UTF-8 bytes.
- Keep the key only for the current CLI admin-menu interaction, discard its reference on exit, and do not write it to URLs, output, logs, source code or persistent client configuration. Discarding a Java reference does not guarantee secure memory erasure.
- All protected responses passing through the interceptor include `Cache-Control: no-store`, including verification, administrative reads, mutation responses and authentication failures. Public endpoints do not require a key, even when an invalid key is supplied.
- Bearer syntax here carries a static shared secret; this is not OAuth 2.0, JWT or a user identity system.
- HTTP does not protect credentials in transit. Use only a trusted local environment. Production deployment requires HTTPS, stronger authentication, access controls and further security review.

## 9. DTO definitions and shared errors

### 9.1 DTO catalog

| DTO | JSON fields and Java types | V3 change |
| --- | --- | --- |
| `SpaceSummaryResponse` | `total_space_count`: int; `occupied_space_count`: int; `available_space_count`: int | Unchanged |
| `FloorSummaryResponse` | `floor_number`: int; `space_summary`: SpaceSummaryResponse | New |
| `ParkingSpaceResponse` | `space_id`: int; `floor_number`: int; `space_number`: int; `current_state`: ParkingSpaceState | New |
| `VehicleEntryRequest` | `plate_number`: String | Unchanged |
| `VehicleEntryResponse` | `lot_id`: int; `session_id`: long; `floor_number`: int; `space_number`: int | Extended |
| `VehicleExitRequest` | `plate_number`: String | Unchanged |
| `VehicleExitResponse` | `parking_duration_min`: long; `parking_fee_krw`: long | Unchanged |
| `ParkingSessionResponse` | `session_id`: long; `plate_number`: String; `entry_time`: Instant; `exit_time`: Instant; `parking_fee_krw`: Long; `floor_number`: int; `space_number`: int | Extended |
| `UpdateLicensePlateRequest` | `plate_number`: String | New |
| `ErrorResponse` | `error_code`: String; `msg`: String | Unchanged |

`ParkingSpaceState` is a new Java enum with exactly two serialized string values: `AVAILABLE` and `OCCUPIED`.

All listed fields are required and non-null in successful V3 DTOs except `ParkingSessionResponse.exit_time` and `ParkingSessionResponse.parking_fee_krw`, which are explicitly null for active sessions. All counts, durations and fees are nonnegative. All nested DTOs use the same snake_case convention. `VehicleEntryResponse` and `ParkingSessionResponse` expose the assignment location as top-level fields, without `space_id` or `current_state`. Plate correction reuses `ParkingSessionResponse`; administrator-only detailed space listing and reallocation retain the full `ParkingSpaceResponse`. Floor and space collections are JSON arrays.

### 9.2 Shared error format

Documented application/business errors and explicitly handled internal state errors use `ErrorResponse`:

```json
{
  "error_code": "PARKING_LOT_NOT_FOUND",
  "msg": "Parking lot with ID 999 was not found."
}
```

HTTP status is conveyed by the response status line. The client branches on HTTP status and stable `error_code`, not the exact human-readable `msg` string. Authentication errors also include the challenge header described in Section 8.

| HTTP status | Error code | Meaning |
| --- | --- | --- |
| 400 Bad Request | `PLATE_NUMBER_INVALID` | Required plate is missing or invalid. |
| 401 Unauthorized | `ADMIN_KEY_INVALID` | Required credentials are missing, malformed or invalid. |
| 404 Not Found | `PARKING_LOT_NOT_FOUND` | Lot does not exist. |
| 404 Not Found | `PARKING_SESSION_NOT_FOUND` | Session does not exist in lot, or exit plate has no history. |
| 404 Not Found | `PARKING_FLOOR_NOT_FOUND` | Floor does not exist in lot. |
| 409 Conflict | `VEHICLE_ALREADY_PARKED` | Active plate uniqueness conflict. |
| 409 Conflict | `PARKING_LOT_FULL` | No available space for entry or automatic reallocation. |
| 409 Conflict | `PARKING_SESSION_ALREADY_EXITED` | Exit with only completed history, or reallocation of a completed session. |
| 500 Internal Server Error | `INTERNAL_SERVER_ERROR` | Unexpected internal state error handled by the application. |
| 503 Service Unavailable | `PARKING_LOT_BUSY` | Handled pessimistic-lock failure or lock wait timeout. |

An unexpected `IllegalStateException` handled by `GlobalExceptionHandler` returns **500 Internal Server Error** with a generic response:

```json
{
  "error_code": "INTERNAL_SERVER_ERROR",
  "msg": "An unexpected internal server error occurred"
}
```

The server logs the exception and stack trace at ERROR level rather than exposing internal exception details to the client. Transaction rollback is governed by the service transaction, not by the HTTP exception handler.

Handled pessimistic-lock failures return **503 Service Unavailable**:

```json
{
  "error_code": "PARKING_LOT_BUSY",
  "msg": "Parking lot is temporarily busy. Check the current state before retrying."
}
```

The handler maps Spring `PessimisticLockingFailureException`, Hibernate `PessimisticEntityLockException` and Jakarta Persistence `LockTimeoutException` to this response. It logs the failure at WARN level. This is not a catch-all for all database failures; clients should inspect the current state before manually retrying a mutation.

Malformed JSON, invalid path parameter types/ranges, unsupported media types and other unexpected database/server failures must not be misrepresented as successful operations. Standard HTTP 4xx/5xx responses apply as appropriate; not every HTTP error is guaranteed to use `ErrorResponse` (Section 10.1). Unexpected failures must not expose credentials, stack traces or database internals to clients.

## 10. Client network failure and retry policy

The V3 CLI implements bounded recovery for ambiguous
transport failures during administrative reallocation
and deletion operations.

The server does not automatically replay failed mutations.
Recovery decisions are made by the client according to
the policies below.

### 10.1 General rules

- Distinguish a received HTTP error from a transport failure such as an `IOException` or timeout with no definitive mutation response.
- When a response has an unexpected HTTP status for the requested operation, the API client attempts to deserialize its body as `ErrorResponse`, regardless of the status code. If the resulting object is non-null and both `error_code` and `msg` are non-null and nonblank, preserve the received status, code and message in `ParkingApiException`.
- If error-body deserialization fails with a Jackson exception or the resulting object/fields are invalid (including empty, malformed or incompatible bodies), return a client-side `ParkingApiException` with the original HTTP status, error code `UNEXPECTED_HTTP_RESPONSE` and message `Unexpected http response: <status>`. This fallback code is generated by the client, not part of the server error-code catalog. Do not parse the body again or infer that a mutation was rolled back.
- This fallback covers error responses; successful-response deserialization failures require separate handling and are not covered by this rule.
- A transport failure does not establish whether the server received, committed or rejected the request.
- A successful follow-up GET describes the current state, not proof of the original mutation's outcome. The original request might still be in flight or another operation might have intervened.
- Do not implement unbounded retries or automatically replay arbitrary state-changing operations. A received `503 PARKING_LOT_BUSY` is a definitive HTTP error, not an ambiguous transport failure; report it and check current state before an explicit retry.
- Read-only GET requests are safe to issue again. Apart from the explicit recovery flows below, general retry automation is not required in V3.
- If execution is interrupted (`InterruptedException`), preserve the Java thread interruption status and stop the current workflow rather than automatically retrying.
- Recovery reads should obtain current server data rather than a stale cached response.
- The CLI HTTP client uses a 3-second connection timeout
  and a 5-second per-request timeout.
- A request timeout does not guarantee that the server-side
  transaction has failed or rolled back.
- A successful HTTP response with an unreadable JSON body
  is handled separately from transport failures.
  The CLI does not automatically replay the mutation or
  initiate transport-failure recovery for that error.

### 10.2 Reallocation recovery

When `POST .../reallocate` fails to deliver a definitive response:

1. Do not automatically resend the POST.
2. Issue one automatic `GET /lots/{lot_id}/parking_sessions/{session_id}` to inspect the session.
3. If GET returns `200`, show the session's current/last assigned space and whether the session is still active. Do not claim the original reallocation succeeded solely from this read.
4. If GET fails (including a session-not-found response), report that the original reallocation outcome could not be confirmed; if absence was observed, report that separately.
5. An additional reallocation requires an explicit administrator decision.

Maximum automatic recovery GETs: **1**. Maximum automatic POST resends: **0**.

### 10.3 Deletion recovery

When `DELETE .../{session_id}` fails to deliver a definitive response:

1. Issue one automatic `GET /lots/{lot_id}/parking_sessions/{session_id}`.
2. If GET returns `404 PARKING_SESSION_NOT_FOUND`, report that the targeted session is absent (the deletion objective is satisfied; the original request's success is not proven).
3. If GET returns `200`, automatically resend the original DELETE once, including the admin key.
4. If that DELETE returns `204` or `404 PARKING_SESSION_NOT_FOUND`, report that the deletion objective is satisfied.
5. If GET fails for any other reason, do not resend DELETE; report the state as unconfirmed. If the resend itself has an ambiguous transport failure, report the outcome as unconfirmed and stop. A definitive HTTP error on the resend is displayed as such without further automatic attempts.

Maximum automatic recovery GETs: **1**. Maximum automatic DELETE resends: **1**. A `404 PARKING_LOT_NOT_FOUND` or arbitrary 404 must not be treated as successful deletion recovery.

The safety of retrying depends on the same stable resource identity, including the prohibition on session ID reuse. A GET-before-retry adds a network round trip but may avoid an unnecessary repeat DELETE.

### 10.4 Operation summary

| Operation | Intended idempotency | V3 automatic recovery |
| --- | --- | --- |
| Public lot availability/session/history GET | Yes (safe reads) | No general retry mechanism required |
| Administrator-only floor/space availability GET | Yes (safe reads) | No general retry mechanism required; include the admin key on every request |
| Admin verification GET | Yes (safe check) | No general retry mechanism required |
| Vehicle entry POST | Not guaranteed | No automatic mutation replay |
| Vehicle exit POST | Not guaranteed across visits | No automatic mutation replay |
| Plate correction PATCH | Idempotent assignment of a specific value | No general automatic mutation retry required |
| Automatic reallocation POST | No | One GET; no POST replay |
| Session DELETE | Yes | One GET; one conditional DELETE replay |

## 11. CLI interaction contract

The V3 CLI implements administrator authentication,
detailed availability navigation, administrative mutations,
and bounded network-failure recovery.

All authoritative parking and allocation decisions remain
on the server.

### 11.1 Main menu

```text
1. View Available Parking Spaces
2. Enter Vehicle
3. Exit Vehicle
4. Search Parking Session
5. View Vehicle Parking History
6. Admin Menu
0. Exit
```

- Main menu option 1 fetches only the public lot summary and displays total, occupied and available space counts. It does not fetch floor summaries or individual-space listings.
- Display the assigned location after successful entry using the top-level `floor_number` and `space_number`. Format it as `B<floor_number>-<space_number>`, padding the space number to a minimum of two digits (e.g., `B2-03`, `B3-100`). The label is generated by the CLI, not returned by the API.
- Display duration and calculated fee after exit, without including the released space in the exit response.
- Session lookup and history show the current or last assigned location using the same display format as entry. The CLI uses `exit_time` to distinguish active and completed sessions; historical location does not indicate current occupancy.
- Display received application errors using their HTTP status, error code and message, including the client-generated fallback for an invalid error body (Section 10.1).

### 11.2 Administrator-only drill-down availability

1. After successful admin-menu verification, select `View Detailed Parking Availability`. Fetch the public lot summary and the protected floor summaries; include the admin key in the floor-summary request.
2. Display overall counts and a dynamically generated list of floors with their availability.
3. On floor selection, fetch only that floor's individual spaces with the admin key and display them in space-number order with clear available/occupied indicators (e.g., `O`/`X`).
4. Provide a manual refresh of the selected floor using the existing GET endpoint; refresh the summary/floor list on returning to floor selection. Include the admin key on every protected GET, including refreshes.
5. Compute a displayed selected-floor count from the same individual-space response if it is shown alongside that response, avoiding mixed-snapshot counts in the detail view.

Separate summary requests can show different points in time. Do not use displayed availability to choose or reserve a space on entry or reallocation. The client does not hard-code floor or space counts. On a protected read returning `401 ADMIN_KEY_INVALID`, do not display a protected result; report the authentication failure.

### 11.3 Administrator menu

```text
1. View Detailed Parking Availability
2. Update License Plate
3. Reallocate Parking Space
4. Delete Parking Session
0. Return to Main Menu
```

Prompt for the admin key and call the verification endpoint before entering the menu. Enter only upon `204`; otherwise deny menu access and display an appropriate failure. Every protected request, including detailed availability reads, includes the key. Administrative mutations identify the target by session ID. After a successful reallocation, display the new space label. For deletion, handle `204` without parsing JSON. Apply the explicit recovery policies in Section 10.
- Administrator key input is hidden when a Java Console
  is available. Otherwise, the CLI warns that input
  cannot be hidden and uses standard input.
- A protected request returning `401 ADMIN_KEY_INVALID`
  terminates the current administrator interaction.
- Hard deletion requires explicit confirmation before
  the initial DELETE request is sent.
- The confirmation does not apply to the bounded recovery
  retry for the same session identifier.

## 12. Compatibility with V2

| Existing operation | V3 contract change |
| --- | --- |
| Lot summary | Same endpoint and response DTO. |
| Vehicle entry | Same endpoint, request, success status and Location header; adds required top-level `floor_number` and `space_number` fields. |
| Vehicle exit | Same endpoint and request/response shape; releases individual assignment internally. |
| Session lookup | Same endpoint; adds required top-level `floor_number` and `space_number` fields. |
| Vehicle history | Same endpoint/query; session array elements add required top-level `floor_number` and `space_number` fields; V3 orders results by entry time descending, then session ID descending. |

The six new endpoints are administrator-only floor summaries, administrator-only floor space listing, plate correction, automatic reallocation, session deletion and admin key verification. The public lot summary remains accessible without a key; the V2 client had no detailed availability endpoints. Existing success codes, fee policy, plate validation and documented business error semantics are preserved where applicable.

The additional response fields are additive for tolerant JSON clients. Strict V2 deserializers may reject unknown properties, and V3 clients require the new assignment information; full backward compatibility is not guaranteed without testing. The V3 CLI and server are intended to be developed and verified against the same V3 contract. No migration of transient V2 in-memory sessions is promised.

## 13. Architecture overview

```mermaid
flowchart TD
    CLI[ConsoleController] --> Client[ParkingApiClient]
    Client -->|HTTP / JSON| Auth[AdminKeyInterceptor]
    Auth -->|Public or valid key| REST[REST Controllers]
    Auth -->|Invalid credentials| Denied[401 Unauthorized]
    REST --> Service[ParkingService]
    Service --> Domain[Session and Space Domain Rules]
    Service --> Repo[JPA Repositories / allocation query]
    Repo --> DB[(MySQL 8.4)]
```

This is a conceptual dependency diagram, not a prescription for class names or ORM mappings.

| Component | Responsibility |
| --- | --- |
| CLI | Input, navigation, display labels, bounded recovery and administrative interaction. |
| API client | HTTP request construction, headers, serialization/deserialization and transport/error translation. |
| REST controllers / error handling | Endpoint mapping, request validation, DTO mapping and consistent HTTP responses. |
| Admin key validation | Method/route public allowlist and shared-secret verification before controller execution. |
| Parking service | Coordinate use cases, business checks and transaction boundaries. |
| Allocation policy | Repository query selects the highest-priority eligible space in floor/space order; the service coordinates it under the lot lock. |
| Domain | Define session and space rules and valid transitions. |
| Persistence layer / MySQL | Durable resource identity, storage, constraints and concurrency protection. |

All authoritative allocation and mutation logic lives on the server. The CLI never independently implements allocation decisions. Flyway manages the schema and initialization, JPA manages persistence, and Section 4.3 describes the implemented lock and isolation policy.

## 14. Verification and acceptance criteria

Phase 1 established the V3 contract. Phases 2–7
implemented the domain model, persistence layer,
transaction management, administrative operations,
HTTP client, CLI and containerized local runtime.

Phase 8 consolidates automated verification and
delivery documentation.

### Automated verification

Verified on 2026-12-24 using:

```bash
./mvnw clean verify
```

| Scenario | Expected result |
| --- | --- |
| Entry into an empty initial lot | B1-01 is assigned. |
| Highest-priority spaces occupied | Next available space is selected in floor/space order. |
| All 45 spaces assigned | Further entry returns 409; no extra session or space assignment. |
| Concurrent entries for different plates | No duplicate active space assignment or capacity overflow. |
| Concurrent entries/correction for the same plate | At most one active session for the plate. |
| Exit | Session completes; space becomes available unless a subsequent transaction assigns it. |
| Historical session queried after its space is reassigned | Last assigned floor/space is retained; neither space ID nor current state is exposed; the historical session remains completed. |
| Entry, session lookup and history response shape | Top-level `floor_number` and `space_number` present; no nested assignment object, space ID or current state. |
| Driver CLI assignment display | Entry, session lookup and history use labels such as B2-03; numbers greater than 99 are not truncated. |
| Existing empty floor / nonexistent floor | Empty floor returns 200 and `[]`; nonexistent floor returns 404 `PARKING_FLOOR_NOT_FOUND` with valid credentials. |
| Handled internal state error | 500 `INTERNAL_SERVER_ERROR`; generic client message; exception and stack trace recorded in server log. |
| HTTP error with valid ErrorResponse | API client preserves the original status, error code and message, including a documented 500 response. |
| HTTP error with malformed, empty or invalid ErrorResponse | API client returns `UNEXPECTED_HTTP_RESPONSE` with the original status. |
| Reallocation succeeds | Highest-priority alternative selected; original released; active count unchanged by operation. |
| Reallocation fails with no alternative | 409; original assignment intact. |
| Plate correction to same value | 200; business state unchanged. |
| Active plate correction conflicts | 409; original plate retained. |
| Completed session plate correction | Allowed even when target plate has an active visit. |
| Delete active session | 204; record removed and assigned space released atomically. |
| Delete completed session referencing a currently occupied space | 204; current assignment unaffected. |
| Repeat deletion | 404 session-not-found; ID remains unavailable for reuse. |
| Unauthorized mutation | 401; no parking state change. |
| Public lot summary without admin key | 200 for a configured lot. |
| Detailed availability with valid admin key | 200; floor summaries and floor-wide space listings match the documented DTOs and ordering. |
| Detailed availability without a valid admin key | Both protected GET endpoints return 401 ADMIN_KEY_INVALID and WWW-Authenticate: Bearer; no protected availability data is disclosed. |
| Main-menu availability | Fetches only the public lot summary; no protected detail requests. |
| Administrator drill-down and refresh | Every protected availability GET includes the admin key; unauthorized responses do not display protected results. |
| Failed transaction | Prior committed business state preserved. |
| Application restart | Sessions, IDs and assignments preserved. |
| Independent availability queries | Each response internally consistent; cross-request changes permitted. |
| Ambiguous reallocation transport failure | One recovery GET; no automatic POST replay. |
| Ambiguous deletion transport failure | One recovery GET; at most one conditional DELETE replay. |
| Missing or blank configured admin key | Startup fails; no insecure default is used. |
| Handled lock timeout | 503 `PARKING_LOT_BUSY`; the rejected transaction does not change committed parking state. |
| Docker Compose recreation with volume retained | Parking data remains available. |

### 14.1 Phase mapping

| Phase | Focus |
| --- | --- |
| 1 / #10 | Requirements and API contract |
| 2 / #11 | Domain model and allocation policy |
| 3 / #12 | MySQL schema and persistence |
| 4 / #13 | Transaction management and concurrency control |
| 5 / #14 | Administrative operations and authentication, including protection of detailed availability reads |
| 6 / #15 | API client and CLI, including administrator-only detailed availability navigation |
| 7 / #16 | Docker and Compose |
| 8 / #17 | Integration testing, optional simulation and documentation |

## 15. Limitations and future improvements

- Logical assignments do not verify physical occupancy. Physical barriers, vehicle detection and compliance are assumptions, not delivered capabilities.
- Floor/space priority is a simple heuristic. Actual distance-based, graph-based or congestion-aware allocation requires more detailed facility data and evaluation. The policy does not establish a globally optimal parking or traffic solution.
- The prototype is not a payment or production parking-control system. Public session/plate-history endpoints expose vehicle-related data; production deployments would need privacy and access-control policies.
- Shared-key authentication has no per-administrator identity or audit trail. Hard-deleted session history cannot be restored through the application. The MVC interceptor protects only its configured route namespaces; it is not a substitute for a production security filter chain. Public endpoints expose vehicle-related information and do not authenticate individual drivers.
- The application preserves all retained visits and only the latest space assignment per visit. Future retention/archival and pagination policies should be driven by actual operational and privacy requirements rather than an arbitrary per-plate record cap.
- Consider `OUT_OF_SERVICE` in V4, including state transition rules, assignment eligibility, summary invariants and corresponding API changes.
- Consider stronger authentication/TLS, audit logs, soft deletion, idempotency keys, aggregate snapshots and live updates in later versions when justified.
- Any optional allocation simulation must disclose facility geometry, workload and driver assumptions, baseline strategy and measurement methodology. Simulated search effort is not evidence of measured real-world congestion reduction.
- Lot-level pessimistic locking serializes parking mutations
  within each lot. This simplifies consistency guarantees
  but may limit write throughput under high contention.
  Production throughput and latency have not been benchmarked.
- Docker Compose provides a reproducible local runtime,
  not production deployment infrastructure. Database backups,
  high availability, automated disaster recovery and
  production-grade secret management are outside V3 scope.