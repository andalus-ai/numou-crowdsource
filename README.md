# Numou Crowdsource

Standalone Numou capability for campaign-based crowdsourcing, task participation, evidence submission, review, and reward eligibility.

## Core/Foundation reuse
- Use Numou Core's numou-foundation-application ExecutionContextProvider for trusted tenant and execution metadata. Do not introduce a Crowdsource-local TenantContext.
- Use Foundation's canonical TenantId throughout domain aggregates, application use cases, repository contracts, and integration ports. Serialize it only at external/persistence boundaries.
- Use Foundation's reactive UnitOfWork and Mutiny Uni end-to-end. Do not block, await, or wrap reactive contracts in synchronous aliases.
- Repository ports retain explicit typed TenantId parameters. Persistence queries must include tenant predicates.

## Ownership boundaries
- Crowdsource owns campaigns, task definitions, participation/assignment, submissions, review decisions, independent submission disputes and appeals, and reward eligibility references.
- Party/Identity owns participant and campaign-owner identities. Persist Party IDs, not duplicate user profiles.
- Document/Media owns uploaded evidence and attachments. Store document identifiers, not binary payloads.
- Finance owns reward money, escrow/holds, payables, settlement, payout, refunds, and reconciliation. Crowdsource emits approved reward obligations/references; it does not implement a wallet or payment ledger.
- Project/Workforce may provide task execution or skills context through ports. Gamelan may orchestrate long-running workflows; domain invariants remain in Crowdsource.

## Implemented workflow foundation
- Campaign, task participation, submission, and review use cases execute through Foundation UnitOfWork and return Mutiny Uni.
- Repository and reward eligibility outbox ports are reactive. Outbox writes must complete inside the same active UnitOfWork as submission and assignment changes.
- Participant/reviewer Party identities come from trusted identity context ports; Core ActorId is not assumed to be a Party ID.
- Participants can release their own CLAIMED assignment through the application service. Release is tenant-scoped, verifies the authenticated Party ID, locks the assignment row, and persists RELEASED in the caller's Foundation UnitOfWork. Repeated release is idempotent; SUBMITTED, COMPLETED, and EXPIRED assignments cannot be released. RELEASED assignments no longer consume capacity under the existing active-status index.

## PostgreSQL schema and adapters
The numou-crowdsource-postgres-schema module packages Flyway-compatible migrations under db/migration. V1 defines tenant-composite primary/foreign keys, lifecycle checks, task capacity metadata, active-assignment uniqueness, tenant-scoped idempotency, submission evidence references, and a transactional outbox table. V2 adds durable worker leases and dead-letter state for outbox dispatch. V3 adds replay counters and the last replay operator/timestamp audit fields. V6 adds tenant-scoped submission dispute records, appeal evidence references, filing/resolution deadlines, independent adjudicator outcomes, and active-appeal uniqueness. V7 aligns active dispute constraints with the `UNDER_REVIEW` state.

Implemented Hibernate Reactive Panache adapters:
- Campaign and task persistence use tenant-scoped composite keys.
- Assignment claiming uses a transaction-scoped PostgreSQL advisory lock for tenant-wide idempotency, followed by a pessimistic task-row lock before capacity checks.
- Assignment lifecycle changes can acquire a pessimistic lock on the tenant-composite assignment key before transition.
- Submission persistence maps evidence Document IDs to JSONB references and uses the schema's tenant-composite key. Each initial submission and each incremented revision appends an immutable content snapshot; review-only state changes do not create duplicate snapshots.
- Reward eligibility appends a versioned JSONB outbox event with a deterministic event ID and tenant-scoped idempotency key. Replays of the same approved submission are idempotent.
- Outbox dispatch persistence claims due events for the trusted current tenant only, using PostgreSQL `FOR UPDATE SKIP LOCKED`, worker leases, lease-expiry recovery, tenant-scoped acknowledgements, retry scheduling, and dead-letter timestamps.
- The framework-neutral `OutboxDispatchService` delivers sequentially outside database transactions, applies bounded exponential retry backoff (15 seconds to 6 hours), and dead-letters after 12 failed attempts. The host supplies `OutboxEventPublisher`; delivery is at-least-once, so consumers must deduplicate by stable event ID.

Important adapter invariants:
- Claiming must lock the tenant-scoped task row (or use an equivalent atomic capacity reservation) inside the active Foundation UnitOfWork transaction, then count capacity-consuming assignments and insert. Never implement capacity as an unlocked count-then-insert.
- Expired assignments must be transitioned to EXPIRED before they are excluded from capacity. The partial unique index intentionally treats CLAIMED and SUBMITTED as capacity-consuming until a state transition is committed.
- Check an idempotency key before creating a new assignment. A retry with the same key returns the original result; reuse of a key for a different command is a conflict.
- Outbox idempotency is tenant-scoped. Reward eligibility uses a stable key derived from the approved submission and writes in the same transaction as review/assignment updates.
- All queries and updates must include tenant ID. Composite keys prevent accidental cross-tenant foreign-key relationships.
- row_version columns provide optimistic concurrency; stale writes must fail rather than overwrite newer state.
- Party, Document, Finance, and Gamelan remain external capability references; there are deliberately no cross-capability foreign keys.

The adapters join the caller's Foundation UnitOfWork and do not create their own transaction. Approval saves the completed assignment and reviewed submission before appending the reward-eligibility event; a failure in any operation must roll back all three writes. Finance remains responsible for converting eligibility into a payable and for all subsequent settlement.

## Assignment expiry worker
`AssignmentExpiryApplicationService.expireDue(batchSize, now)` expires due, unsubmitted CLAIMED assignments for the current tenant inside the Foundation UnitOfWork. The PostgreSQL adapter selects rows ordered by expiry using `FOR UPDATE SKIP LOCKED`, so concurrent workers can process disjoint batches. The transition is committed before those assignments stop consuming task capacity. SUBMITTED assignments are deliberately excluded; review must resolve them. The host scheduler must establish a trusted tenant execution context and invoke the worker per tenant; Crowdsource does not run an unscoped cross-tenant sweep. Outbox dispatch follows the same rule: the service resolves the tenant from `ExecutionContextProvider`, and the PostgreSQL claim query filters by tenant before leasing.

## Submission review and revision lifecycle
- A submission keeps one stable ID across revision attempts; `revisionNumber` begins at 1 and increments only on successful resubmission.
- Review decisions are append-only in `crowd_submission_review`, uniquely keyed by tenant, submission, and revision. Each decision records reviewer Party ID, decision, feedback, and timestamp.
- A `REVISION_REQUESTED` decision requires actionable feedback. The current submission returns to `SUBMITTED` only through the authenticated participant's resubmit use case; a reviewer cannot decide the same revision again before resubmission.
- Every submitted revision has an immutable `crowd_submission_revision` snapshot containing its evidence Document IDs, response text, and submission timestamp. The current `crowd_submission` row remains the mutable lifecycle projection; prior content snapshots are never updated or deleted by resubmission.
- Resubmission updates the current evidence Document ID list and response text, clears current reviewer fields, updates `submittedAt`, and increments `revisionNumber`. It appends the new content snapshot in the same Foundation UnitOfWork transaction. Historical review rows preserve prior feedback and decision, correlated by revision number.
- Resubmission is rejected at or after the task `closesAt`. Evidence binaries remain owned by Document/Media.
- The review-history insert and current submission update run in the same Foundation UnitOfWork transaction. A failed write must roll back both.
- Approval continues to complete the participant assignment and append Finance-facing reward eligibility in the same transaction. Revision requests do not complete the assignment or trigger Finance events.

## Submission dispute and appeal lifecycle
- Only the authenticated submitting participant may appeal a rejected submission. The appeal is bound to the exact rejected submission revision and records the original reviewer Party ID, reason, Document ID evidence references, filing timestamp, and host-policy deadlines.
- Appeal filing and resolution deadlines are supplied by the host through `DisputePolicy`; Crowdsource does not hard-code jurisdictional or program-specific appeal windows.
- Dispute adjudication uses a separate trusted `DisputeAdjudicatorContext`. The adjudicator must be different from both the appellant and original reviewer.
- One active appeal per submission is enforced by locking the tenant-scoped submission row and a PostgreSQL partial unique index. Resolved disputes remain in history; a subsequent appeal may be opened as a new record.
- Resolution outcomes are `UPHELD`, `OVERTURNED`, or `REMANDED`. The resolution and a versioned `crowdsource.submission-dispute.resolved` outbox event are committed in the same Foundation UnitOfWork.
- The appellant may withdraw an appeal only while it remains unassigned and `OPEN`; withdrawal is persisted with a versioned outbox event in the same Foundation UnitOfWork.
- Dispute resolution does not directly rewrite the original review decision, approve a submission, complete an assignment, or create a reward payable. The host workflow consumes the resolution event and coordinates any permitted follow-up. Finance remains the sole owner of reward obligations and settlement.

## Next slices
1. Complete the participant assignment release/cancellation lifecycle (tracked separately).
1. Add explicit dispute withdrawal/reopen policy and adjudication assignment/queue operations.
2. Add worker observability and operational reporting.


## PostgreSQL integration verification
The PostgreSQL adapter test suite includes Testcontainers-backed checks against PostgreSQL 16:
- Flyway applies the packaged V1–V7 migrations (V5 from the immutable submission revision-history change must be applied before V6), including dead-letter replay audit constraints and dispute schema constraints.
- Composite tenant foreign keys reject cross-tenant task-to-campaign references.
- Active participant assignment and tenant-wide assignment idempotency constraints reject duplicates.
- Reward eligibility outbox idempotency is unique per tenant.
- A database transaction containing both an approved submission and its outbox event rolls back both writes together.

Run with Java 21 and Docker available:

```bash
mvn -pl numou-crowdsource-quarkus -am test
```

The schema suite is configured to skip when Docker is unavailable. A separate Quarkus test resource boots PostgreSQL, applies the same Flyway migration, and starts the Hibernate Reactive application against that database. The adapter tests cover submission JSONB round-tripping, tenant-scoped reads, idempotent reward-outbox JSONB persistence, outbox lease exclusivity and expired-lease recovery, submission review persistence, concurrent capacity-one claims, concurrent retries using one idempotency key, and rollback of assignment/submission writes when the outbox rejects a conflicting event. The rollback test in this module exercises the persistence transaction boundary directly. The Quarkus composition module separately exercises approval commit, outbox-conflict rollback, and competing review decisions through the actual SubmissionApplicationService and Core PgUnitOfWork.
## Remaining quality gates and next slices
- Tenant-scoped outbox dispatch, dead-letter inspection/replay, and replay audit tests have been added; Maven compilation and PostgreSQL execution remain quality gates. Maven compilation and live database tests have not yet been run for these Quarkus adapter tests; do not treat the adapter as production-verified.
- Explicit participant release/cancellation and dispute/appeal lifecycle remain future slices.


## Application-service review integration gate

SubmissionApplicationService remains framework-neutral and is now composed by `numou-crowdsource-quarkus`. The composition module requires host-provided Foundation ExecutionContextProvider, Crowdsource ParticipantContext and ReviewerContext beans, and reuses Core's actual PgUnitOfWork. Its Testcontainers-backed tests invoke the application service for approval commit, outbox-conflict rollback, and competing review decisions. These tests are authored but not yet executed. Do not replace the Core UnitOfWork with a test-only Panache wrapper; tests must exercise the real Foundation integration contract.

The production composition boundary now exists in `numou-crowdsource-quarkus`. It wires the framework-neutral application services to the PostgreSQL adapters and reuses Core's `PgUnitOfWork`. The host must supply trusted CDI beans for Foundation `ExecutionContextProvider` and Crowdsource `ParticipantContext`/`ReviewerContext`; no tenant or Party identity fallback is provided. Party identity must come from trusted authentication/identity context; never infer Party IDs from generic Foundation ActorId.


## Review concurrency
SubmissionRepository exposes a dedicated tenant-scoped `findForReviewByTenantAndId` operation. The PostgreSQL adapter acquires a pessimistic write lock on the tenant-composite submission key; SubmissionApplicationService uses this operation inside its Foundation UnitOfWork before deriving a review decision. This serializes competing review decisions so a second reviewer observes the first committed state instead of approving/rejecting from a stale SUBMITTED snapshot. The Quarkus adapter suite includes a concurrent decision test for this lock contract. This test exercises the repository/transaction behavior directly; full SubmissionApplicationService integration still depends on production composition for trusted execution and Party identity contexts plus the Foundation UnitOfWork bean.


## Quarkus production composition

The `numou-crowdsource-quarkus` module provides CDI producers for the campaign, task participation, and submission application services. It reuses the existing PostgreSQL adapter beans and Core's `numou-aggregate-persistence` `PgUnitOfWork` implementation, which delegates to Hibernate Reactive Panache transactions.

The host application must provide trusted CDI implementations of Foundation `ExecutionContextProvider` and Crowdsource `ParticipantContext` and `ReviewerContext`. The module deliberately has no default tenant or Party identity provider: missing trust-boundary beans should fail CDI startup rather than silently use anonymous identities or infer Party IDs from `ActorId`.

This is a composition boundary, not an authentication adapter. The host remains responsible for mapping its authenticated principal and authorization decisions to Party IDs and the canonical Foundation execution context. The composition module includes Testcontainers-backed application-service tests for approval commit, outbox-conflict rollback, and competing review decisions using test-only context alternatives and the production Core PgUnitOfWork. These tests are authored but have not been executed; Maven compilation and Quarkus/Testcontainers verification remain required. Run the complete adapter and composition suites with Java 21, Docker, and resolvable Numou Core snapshot artifacts using `mvn -pl numou-crowdsource-quarkus -am test`.


## Outbox delivery contract

Outbox dispatch is tenant-isolated: `claimDue` requires a typed `TenantId`, the PostgreSQL claim CTE filters `tenant_id` before locking, and `OutboxDispatchService` obtains that tenant from the trusted Foundation execution context. A worker cannot lease another tenant's pending events. The host must establish one trusted tenant context per dispatch invocation.

The outbox is a durable handoff, not a transport implementation. `OutboxDispatchService` resolves the tenant from Foundation `ExecutionContextProvider` inside a short Foundation UnitOfWork, claims a bounded batch only for that tenant, commits the leases, and then calls the host-provided `OutboxEventPublisher` without holding database locks. A successful publish is acknowledged only by the worker that owns the lease. Failed publishes release the lease and schedule bounded exponential retry; the twelfth failed attempt is marked dead-lettered and is no longer automatically claimed. An expired lease is eligible for another worker, which intentionally provides at-least-once delivery. Publishers and downstream consumers must use the stable outbox event ID for deduplication. Operational replay and transport-specific routing remain host-runtime responsibilities.

V2 migration must be applied before using the dispatch adapter. V3 enables replay auditing for dead-letter operations. Maven compilation and live PostgreSQL verification for this slice have not yet been run; do not treat it as production-verified.
The assignment expiry worker and its PostgreSQL locking tests are authored but have not been executed. The host must supply tenant-scoped scheduling; do not run an unscoped job that enumerates tenant IDs outside the trusted execution-context contract.



## Dead-letter operations

`OutboxDeadLetterApplicationService` exposes tenant-scoped inspection and explicit replay. Both operations resolve the tenant from Foundation `ExecutionContextProvider` and run through the Foundation `UnitOfWork`. The host must provide `OutboxOperationsAuthorization`; there is no permissive default. The Quarkus composition module exposes the use case but does not add an unauthenticated REST endpoint. Inspection and replay are authorized separately, and replay records the host-authenticated opaque operator reference without assuming it is a Party ID.

Replay is conditional on the event still being dead-lettered and unpublished. It clears the dead-letter state and any stale lease, resets the attempt counter for a new delivery cycle, schedules the event immediately, and increments durable `replay_count` plus `last_replayed_at`/`last_replayed_by` audit metadata. The previous error remains visible until the next successful publish clears it or another failure replaces it. Cross-tenant inspection and replay are rejected by tenant predicates. The host runtime remains responsible for exposing these operations through its authenticated administrative interface.
