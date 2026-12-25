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

## PostgreSQL schema and adapters
The numou-crowdsource-postgres-schema module packages Flyway-compatible migrations under db/migration. V1 defines tenant-composite primary/foreign keys, lifecycle checks, task capacity metadata, active-assignment uniqueness, tenant-scoped idempotency, submission evidence references, and a transactional outbox table.

Implemented Hibernate Reactive Panache adapters:
- Campaign and task persistence use tenant-scoped composite keys.
- Assignment claiming uses a transaction-scoped PostgreSQL advisory lock for tenant-wide idempotency, followed by a pessimistic task-row lock before capacity checks.
- Submission persistence maps evidence Document IDs to JSONB references and uses the schema's tenant-composite key.
- Reward eligibility appends a versioned JSONB outbox event with a deterministic event ID and tenant-scoped idempotency key. Replays of the same approved submission are idempotent.

Important adapter invariants:
- Claiming must lock the tenant-scoped task row (or use an equivalent atomic capacity reservation) inside the active Foundation UnitOfWork transaction, then count capacity-consuming assignments and insert. Never implement capacity as an unlocked count-then-insert.
- Expired assignments must be transitioned to EXPIRED before they are excluded from capacity. The partial unique index intentionally treats CLAIMED and SUBMITTED as capacity-consuming until a state transition is committed.
- Check an idempotency key before creating a new assignment. A retry with the same key returns the original result; reuse of a key for a different command is a conflict.
- Outbox idempotency is tenant-scoped. Reward eligibility uses a stable key derived from the approved submission and writes in the same transaction as review/assignment updates.
- All queries and updates must include tenant ID. Composite keys prevent accidental cross-tenant foreign-key relationships.
- row_version columns provide optimistic concurrency; stale writes must fail rather than overwrite newer state.
- Party, Document, Finance, and Gamelan remain external capability references; there are deliberately no cross-capability foreign keys.

The adapters join the caller's Foundation UnitOfWork and do not create their own transaction. Approval saves the completed assignment and reviewed submission before appending the reward-eligibility event; a failure in any operation must roll back all three writes. Finance remains responsible for converting eligibility into a payable and for all subsequent settlement.

## Next slices
1. Add concurrent multi-connection claim and idempotency race tests, including capacity-one contention.
2. Exercise review/approval through the application service and prove assignment, submission, and outbox rollback together.
3. Add resubmission after revision, assignment expiry/release workers, and dispute/appeal lifecycle.


## PostgreSQL integration verification
The PostgreSQL adapter test suite includes Testcontainers-backed checks against PostgreSQL 16:
- Flyway applies the packaged V1 migration.
- Composite tenant foreign keys reject cross-tenant task-to-campaign references.
- Active participant assignment and tenant-wide assignment idempotency constraints reject duplicates.
- Reward eligibility outbox idempotency is unique per tenant.
- A database transaction containing both an approved submission and its outbox event rolls back both writes together.

Run with Java 21 and Docker available:

```bash
mvn -pl numou-crowdsource-quarkus -am test
```

The schema suite is configured to skip when Docker is unavailable. A separate Quarkus test resource boots PostgreSQL, applies the same Flyway migration, and starts the Hibernate Reactive application against that database. The adapter tests cover submission JSONB round-tripping, tenant-scoped reads, idempotent reward-outbox JSONB persistence, concurrent capacity-one claims, concurrent retries using one idempotency key, and rollback of assignment/submission writes when the outbox rejects a conflicting event. The rollback test in this module exercises the persistence transaction boundary directly. The Quarkus composition module separately exercises approval and rollback through the actual SubmissionApplicationService and Core PgUnitOfWork.
## Remaining quality gates and next slices
- Application-service-level review/approval tests, review concurrency/optimistic-lock behavior, and outbox recovery remain quality gates. Maven compilation and live database tests have not yet been run for these Quarkus adapter tests; do not treat the adapter as production-verified.
- Resubmission after revision, assignment expiry/release workers, and dispute/appeal lifecycle remain future slices.


## Application-service review integration gate

SubmissionApplicationService is currently a framework-neutral application class constructed from ports; the Quarkus adapter tests do not yet invoke it. A real integration test requires production composition for Foundation ExecutionContextProvider, Crowdsource ParticipantContext and ReviewerContext, and the actual Foundation UnitOfWork implementation. This repository currently has no declared production composition module supplying those beans. Do not solve this with a test-only UnitOfWork that merely wraps Panache.withTransaction; that would test a substitute rather than the Foundation integration contract.

The production composition boundary now exists in `numou-crowdsource-quarkus`. It wires the framework-neutral application services to the PostgreSQL adapters and reuses Core's `PgUnitOfWork`. The host must supply trusted CDI beans for Foundation `ExecutionContextProvider` and Crowdsource `ParticipantContext`/`ReviewerContext`; no tenant or Party identity fallback is provided. Party identity must come from trusted authentication/identity context; never infer Party IDs from generic Foundation ActorId.


## Review concurrency
SubmissionRepository exposes a dedicated tenant-scoped `findForReviewByTenantAndId` operation. The PostgreSQL adapter acquires a pessimistic write lock on the tenant-composite submission key; SubmissionApplicationService uses this operation inside its Foundation UnitOfWork before deriving a review decision. This serializes competing review decisions so a second reviewer observes the first committed state instead of approving/rejecting from a stale SUBMITTED snapshot. The Quarkus adapter suite includes a concurrent decision test for this lock contract. This test exercises the repository/transaction behavior directly; full SubmissionApplicationService integration still depends on production composition for trusted execution and Party identity contexts plus the Foundation UnitOfWork bean.


## Quarkus production composition

The `numou-crowdsource-quarkus` module provides CDI producers for the campaign, task participation, and submission application services. It reuses the existing PostgreSQL adapter beans and Core's `numou-aggregate-persistence` `PgUnitOfWork` implementation, which delegates to Hibernate Reactive Panache transactions.

The host application must provide trusted CDI implementations of Foundation `ExecutionContextProvider` and Crowdsource `ParticipantContext` and `ReviewerContext`. The module deliberately has no default tenant or Party identity provider: missing trust-boundary beans should fail CDI startup rather than silently use anonymous identities or infer Party IDs from `ActorId`.

This is a composition boundary, not an authentication adapter. The host remains responsible for mapping its authenticated principal and authorization decisions to Party IDs and the canonical Foundation execution context. The composition module includes Testcontainers-backed application-service tests for approval commit, outbox-conflict rollback, and competing review decisions using test-only context alternatives and the production Core PgUnitOfWork. These tests are authored but have not been executed; Maven compilation and Quarkus/Testcontainers verification remain required. Run the complete adapter and composition suites with Java 21, Docker, and resolvable Numou Core snapshot artifacts using `mvn -pl numou-crowdsource-quarkus -am test`.
