# Numou Crowdsource

Standalone Numou capability for campaign-based crowdsourcing, task participation, evidence submission, review, and reward eligibility.

## Core/Foundation reuse
- Use Numou Core's numou-foundation-application ExecutionContextProvider for trusted tenant and execution metadata. Do not introduce a Crowdsource-local TenantContext.
- Use Foundation's canonical TenantId throughout domain aggregates, application use cases, repository contracts, and integration ports. Serialize it only at external/persistence boundaries.
- Use Foundation's reactive UnitOfWork and Mutiny Uni end-to-end. Do not block, await, or wrap reactive contracts in synchronous aliases.
- Repository ports retain explicit typed TenantId parameters. Persistence queries must include tenant predicates.

## Ownership boundaries
- Crowdsource owns campaigns, task definitions, participation/assignment, submissions, review decisions, disputes (later slice), and reward eligibility references.
- Party/Identity owns participant and campaign-owner identities. Persist Party IDs, not duplicate user profiles.
- Document/Media owns uploaded evidence and attachments. Store document identifiers, not binary payloads.
- Finance owns reward money, escrow/holds, payables, settlement, payout, refunds, and reconciliation. Crowdsource emits approved reward obligations/references; it does not implement a wallet or payment ledger.
- Project/Workforce may provide task execution or skills context through ports. Gamelan may orchestrate long-running workflows; domain invariants remain in Crowdsource.

## Implemented workflow foundation
- Campaign, task participation, submission, and review use cases execute through Foundation UnitOfWork and return Mutiny Uni.
- Repository and reward eligibility outbox ports are reactive. Outbox writes must complete inside the same active UnitOfWork as submission and assignment changes.
- Participant/reviewer Party identities come from trusted identity context ports; Core ActorId is not assumed to be a Party ID.

## PostgreSQL schema baseline
The `numou-crowdsource-postgres-schema` module packages Flyway-compatible migrations under `db/migration`. V1 defines tenant-composite primary/foreign keys, lifecycle checks, task capacity metadata, active-assignment uniqueness, tenant-scoped idempotency, submission evidence references, and a transactional outbox table.

Important adapter invariants:
- Claiming must lock the tenant-scoped task row (or use an equivalent atomic capacity reservation) inside the active Foundation UnitOfWork transaction, then count capacity-consuming assignments and insert. Never implement capacity as an unlocked count-then-insert.
- Expired assignments must be transitioned to `EXPIRED` before they are excluded from capacity. The partial unique index intentionally treats `CLAIMED` and `SUBMITTED` as capacity-consuming until a state transition is committed.
- Check an idempotency key before creating a new assignment. A retry with the same key returns the original result; reuse of a key for a different command is a conflict.
- Outbox idempotency is tenant-scoped. Reward eligibility uses a stable key derived from the approved submission and writes in the same transaction as review/assignment updates.
- All queries and updates must include tenant ID. Composite keys prevent accidental cross-tenant foreign-key relationships.
- `row_version` columns are reserved for optimistic concurrency in adapters; do not silently ignore stale updates.
- Party, Document, Finance, and Gamelan remain external capability references; there are deliberately no cross-capability foreign keys.

The PostgreSQL adapter module currently implements tenant-scoped campaign and task persistence with Hibernate Reactive Panache. Assignment claiming now has a dedicated adapter using a transaction-scoped PostgreSQL advisory lock for tenant-wide idempotency, followed by a pessimistic task-row lock before capacity checks. Submission and transactional outbox adapters remain outstanding; do not treat this partial adapter as production-complete.

## Next slices
1. Submission and transactional outbox adapters, plus PostgreSQL integration tests for tenant isolation, idempotency races, and capacity races.
2. Resubmission after revision, assignment expiry/release workers, and dispute/appeal lifecycle.
3. PostgreSQL integration tests for tenant isolation, capacity races, duplicate commands, rollback, and reward handoff recovery.


## PostgreSQL integration verification
The PostgreSQL adapter test suite includes Testcontainers-backed checks against PostgreSQL 16:
- Flyway applies the packaged V1 migration.
- Composite tenant foreign keys reject cross-tenant task-to-campaign references.
- Active participant assignment and tenant-wide assignment idempotency constraints reject duplicates.
- Reward eligibility outbox idempotency is unique per tenant.
- A database transaction containing both an approved submission and its outbox event rolls back both writes together.

Run with Java 21 and Docker available:

```bash
mvn -pl numou-crowdsource-postgres-adapter -am test
```

The Testcontainers suite is configured to skip when Docker is unavailable. These tests exercise PostgreSQL schema constraints and transaction semantics; they do not yet boot Quarkus or exercise Hibernate Reactive Panache adapters end-to-end. Adapter-level tests and concurrent multi-connection race tests remain follow-up work.
