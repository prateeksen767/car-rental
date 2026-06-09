# Car Rental System — Interview Guide

---

## 1. Architecture & Design Decisions

### Q: Walk me through your overall architecture.

**A:**
The system follows a classic layered Spring Boot architecture:

```
Controller  →  Service  →  Repository  →  DB (H2/JPA)
```

- **Controller** handles HTTP: request parsing, validation, error mapping.
- **Service** owns all domain logic: availability checking, overlap detection, reservation lifecycle.
- **Repository** contains the critical JPQL queries, especially the overlap query.
- **Model/DTOs** are kept separate — entities model persistence, DTOs model the API contract.

The most interesting design decision is **where availability logic lives**: I put it in the service layer, not the entity. A Car doesn't "know" whether it's available — availability is a relationship between a Car, a Reservation, and a time window. That's a service-level concept.

---

### Q: Why two layers of availability checking — COUNT query + then findBusyCarIds?

**A:**
They serve different purposes:

1. **`countOverlappingActiveReservations`** — fast O(1) memory check: "Is there at least one car available?" This avoids loading any Car entities.
2. **`findBusyCarIdsByTypeAndPeriod`** — only called if step 1 confirms availability. It returns the IDs of booked cars so we can pick one that is free.

This is a deliberate performance trade-off. We pay one extra query when we know availability exists, instead of always loading all cars. In a fleet of 1,000 cars, the COUNT approach scales much better.

---

### Q: Explain the overlap detection algorithm.

**A:**
Two time intervals **[A, B]** and **[C, D]** overlap if and only if:

```
A < D  AND  C < B
```

This is Allen's interval algebra "overlaps" condition. In JPQL:

```java
r.startDateTime < :end AND r.endDateTime > :start
```

Using **strict `<`** (not `<=`) means:
- A car returned at noon can be rented starting at noon — no dead time required.
- Two back-to-back reservations `[T, T+3]` and `[T+3, T+6]` do NOT overlap.

This is intentional. If the business required a cleaning gap (e.g., 2 hours between rentals), you'd add a buffer: `r.endDateTime + 2h > :start`.

---

### Q: Why @Transactional on makeReservation?

**A:**
Without a transaction, a race condition exists:

1. Thread A checks availability → 1 car free.
2. Thread B checks availability → 1 car free.
3. Thread A books the car.
4. Thread B books the same car → **double booking**.

`@Transactional` ensures the check + insert is atomic. In a production system with high concurrency, you'd also want:
- **Pessimistic locking** (`SELECT FOR UPDATE`) on the overlap query, or
- A **unique constraint** at the DB level on `(car_id, overlapping_period)`, or
- **Optimistic locking** with a version field on Reservation.

For this exercise, `@Transactional` with default isolation (READ_COMMITTED in H2) is sufficient, and I've noted the limitation in comments.

---

### Q: Why store `endDateTime` explicitly instead of computing it from `startDateTime + numberOfDays`?

**A:**
Two reasons:
1. **Query efficiency** — the overlap JPQL query `r.endDateTime > :start` can use a DB index on `end_date_time`. Computing it on-the-fly would require a function call, which typically can't use indexes.
2. **Resilience to business rule changes** — if rentals ever allow hourly rates, returning early, or extensions, the derived value may diverge from `start + days`. Storing it explicitly preserves the true return time.

---

### Q: Why is `status` a field instead of deleting cancelled reservations?

**A:**
Soft deletes preserve the audit trail. You can answer questions like:
- "How many bookings did we get vs. cancel in March?"
- "Which customer cancelled most often?"
- "What was the utilization rate this week?"

Deleting would destroy that data. The status enum (`ACTIVE`, `CANCELLED`, `COMPLETED`) also models a proper state machine — you can add lifecycle rules (e.g., only ACTIVE can be CANCELLED, only past ACTIVE become COMPLETED).

---

## 2. OOP & SOLID Principles

### Q: Where do you demonstrate OOP principles?

**A:**

| Principle | Where |
|---|---|
| **Single Responsibility** | `Car` — only fleet identity; `Reservation` — only booking data; `ReservationService` — only domain orchestration |
| **Open/Closed** | Adding a new `CarType` (e.g., `MINIVAN`) requires touching only the enum and the fleet seeder — no service/repository changes |
| **Liskov** | Not heavily used here, but `CarRepository` and `ReservationRepository` extend `JpaRepository` and can be substituted transparently |
| **Interface Segregation** | Repositories expose only the queries actually needed — no god-interface |
| **Dependency Inversion** | `ReservationService` depends on `CarRepository`/`ReservationRepository` interfaces, not concrete implementations — injectable and mockable |

---

### Q: How would you add a new car type?

**A:**
Add the value to `CarType`:

```java
public enum CarType {
    SEDAN, SUV, VAN, MINIVAN  // ← only change required
}
```

And add cars to the seeder. **Zero changes** to the service, repository, or controller. This is the Open/Closed principle in action — the system is open for extension, closed for modification.

---

## 3. Testing Strategy

### Q: Why two test classes — unit tests with Mockito AND integration tests with H2?

**A:**
They test different things and complement each other:

| | Unit Tests (`ReservationServiceTest`) | Integration Tests (`...IntegrationTest`) |
|---|---|---|
| **Speed** | ~50ms (no Spring) | ~3-5s (Spring context) |
| **Purpose** | Service logic, edge cases, error handling | Real query behavior, DB constraints, full stack |
| **Best for** | Validating branching logic, exception paths | Validating the overlap JPQL query, transaction behavior |
| **Isolation** | Mocked — DB never involved | Real H2 DB, @Transactional rollback per test |

The overlap query (`startDateTime < :end AND r.endDateTime > :start`) **cannot be meaningfully tested with Mockito alone** — you can only verify it was called. The integration tests verify the actual overlap semantics against a real SQL engine.

---

### Q: Why use `@Transactional` on integration tests?

**A:**
Each test method runs inside a transaction that is **rolled back** at the end. This means:
- Tests are isolated — no shared mutable state between tests.
- No `@BeforeEach` cleanup needed.
- The `setUp()` that saves cars is also rolled back — fleet is fresh each test.

This is much faster than `@DirtiesContext` (which restarts the Spring context) and cleaner than manual deletes.

---

### Q: What overlap scenarios does your test suite cover?

**A:**
The integration tests cover all the classic interval overlap cases:

```
Case 1: [---NEW---]
                    [--EXISTING--]   → NO overlap (before)

Case 2:          [---NEW---]
                    [--EXISTING--]   → OVERLAP (starts inside)

Case 3:     [-------NEW-------]
                [--EXISTING--]       → OVERLAP (wraps)

Case 4:              [--NEW--]
               [--EXISTING-----]     → OVERLAP (contained)

Case 5:                   [--NEW--]
               [--EXISTING--]        → OVERLAP (ends inside)

Case 6:                       [--NEW--]
               [--EXISTING--]        → NO overlap (after)

Case 7: [--A--][--B--]               → NO overlap (back-to-back, strict <)
```

Cases 2–5 appear explicitly as test methods.

---

## 4. Scalability & Production Readiness

### Q: What would you change for a production deployment?

**A:**

1. **Concurrency**: Add `SELECT FOR UPDATE` pessimistic locking on the availability query, or a unique constraint at the DB level to prevent double bookings under load.

2. **Persistence**: Replace H2 with PostgreSQL/MySQL. The JPQL query is DB-agnostic and will work unchanged.

3. **Authentication**: Add Spring Security with JWT — customers can only see/cancel their own reservations.

4. **Pricing**: Add a `PricingService` that calculates cost based on `CarType × days × season`. Could be a Strategy pattern.

5. **Audit log**: Add a `ReservationAuditLog` entity for tracking who changed what and when.

6. **API versioning**: Already done — `/api/v1/...` prefix.

7. **Observability**: Add Micrometer metrics for reservation rates, cancellation rates, utilization per car type.

---

### Q: What's the DB index strategy and why?

**A:**
```java
@Index(name = "idx_car_status_dates",
       columnList = "car_id, status, start_date_time, end_date_time")
```

The overlap query always filters on `car_id` (via join to `cars.type`), `status = ACTIVE`, and the date range. A composite index on these four columns means the DB can satisfy the entire WHERE clause from the index without touching the table (index-only scan in most engines).

Without this index, every reservation query would be a full table scan — O(n) in the number of reservations. With it, it's O(log n).

---

### Q: How would you handle double-booking under high concurrency?

**A:**
Three complementary approaches:

1. **Application-level**: `@Transactional` with `SERIALIZABLE` isolation — correct but slow.
2. **Pessimistic locking**: `SELECT ... FOR UPDATE SKIP LOCKED` — good for high-write, low-contention scenarios.
3. **Database constraint**: Partial unique index on `(car_id, status)` with a check that no two ACTIVE reservations overlap for the same car — this is the nuclear option but guarantees correctness at the storage layer regardless of application bugs.

For the interview exercise, I've gone with `@Transactional` and documented the gap.

---

## 5. Deliberate Trade-offs

### Q: What did you consciously NOT implement and why?

**A:**

| Skipped | Reason |
|---|---|
| **Pricing/payment** | Not in spec; would add significant scope without testing insight |
| **Car rotation/load balancing** | First-available selection is correct; optimal rotation is premature optimization |
| **Full Spring Security** | Auth is infrastructure, not domain logic — would obscure the interesting parts |
| **Flyway/Liquibase migrations** | H2 + JPA DDL auto is sufficient for a demo; production would need proper migration tooling |
| **Concurrent stress tests** | Would require a test harness like Gatling or JMeter — out of scope for a unit test exercise |

The philosophy: **invest in the core domain** (overlap detection, reservation lifecycle, test coverage of edge cases) and stub the infrastructure.


Here's the full picture. Each flow follows the same 4-step path: **Client → Controller → Service → DB**, with a dashed line showing the response coming back.

**Flow 1 — POST (Make reservation):** The most complex one. Service runs the overlap COUNT query, picks a free car, persists the reservation. Returns 201 with the assigned car's details. Fails with 409 if all cars of that type are booked.

**Flow 2 — GET /availability (Check without booking):** Read-only. Service fires just the COUNT query — nothing is written to the DB. Useful for checking before committing.

**Flow 3 — GET /{id} (Fetch one reservation):** Simplest read. Fails with 404 if the ID doesn't exist.

**Flow 4 — DELETE /{id} (Cancel):** No physical delete happens. Service flips `status` from `ACTIVE` to `CANCELLED` and saves. The record stays in the DB for auditing. Fails with 400 if already cancelled.

**Flow 5 — GET /customer/{name} (All active for a customer):** Filters by `customerName` AND `status = ACTIVE` — cancelled reservations are excluded automatically.

All error paths funnel through `GlobalExceptionHandler`, which returns a consistent JSON envelope: `{ timestamp, status, error, message }`.