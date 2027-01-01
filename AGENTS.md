# Repository Guidance

## Purpose
This repository owns the standalone Numou Crowdsource capability: campaigns, task participation, evidence submissions, reviews, disputes, and reward eligibility.

## Architecture rules
- Keep domain code framework-free. Separate domain, application ports/use cases, and infrastructure adapters.
- Reuse Numou Core/Foundation contracts before adding local equivalents. Read the live Core module inventory and Maven ownership documents when selecting a shared contract.
- Application services use numou-foundation-application ExecutionContextProvider and Foundation TenantId. Do not add a parallel tenant context.
- Use Foundation's reactive UnitOfWork directly. Application use cases and repository/outbox ports return Mutiny Uni; never block or add a synchronous transaction facade.
- Every tenant-owned persistence query and mutation must include typed TenantId scope. Preserve tenant-composite keys and foreign keys in PostgreSQL.
- PostgreSQL claim adapters must reserve capacity under a task-row lock or equivalent atomic mechanism in the active UnitOfWork transaction. An unlocked count-then-insert is forbidden.
- Enforce idempotency at the database boundary. Active assignment uniqueness and idempotency keys must survive concurrent requests and process restarts.
- Outbox writes must join the same transaction as the domain state change. Use stable event versions and tenant-scoped idempotency keys.
- Dispatch outbox rows only for the current trusted tenant from Foundation `ExecutionContextProvider`; include `tenant_id` in the claim CTE before `FOR UPDATE SKIP LOCKED`. Never claim across tenants or hold a database transaction open while calling a transport publisher.
- Delivery is at-least-once. Consumers deduplicate by stable event ID; acknowledge/retry only when the current worker owns the lease. Dead-lettered events require explicit operational replay.
- Expired assignments remain capacity-consuming until their state is transitioned to EXPIRED. Never infer expiration only from a timestamp in one query while leaving the row active.
- Assignment expiry workers operate for one trusted tenant per Foundation execution context. Select due CLAIMED rows using `FOR UPDATE SKIP LOCKED` in the caller's UnitOfWork; never perform an unscoped tenant sweep.
- Expire only CLAIMED assignments. SUBMITTED assignments remain capacity-consuming until review resolves them. Domain expiry must reject transitions before `expiresAt`.
- Use row_version for optimistic concurrency; reject stale writes rather than overwriting newer state.
- Party/Identity owns participant and campaign-owner identity; store Party references, not duplicate profiles.
- Appeal filing is participant-only and only follows a rejected submission. Lock the tenant-scoped submission before checking its status or active appeal; enforce one active appeal per submission with a partial unique index.
- Appeal filing and resolution deadlines are host policy through `DisputePolicy`; do not hard-code jurisdictional windows.
- Only the authenticated appellant may withdraw an appeal, and only while it remains `OPEN` (before adjudication assignment). Withdrawal state and its versioned outbox event must commit in the same Foundation UnitOfWork.
- `UNDER_REVIEW` is an active dispute state and must remain covered by database lifecycle checks and the active-appeal uniqueness predicate.
- Dispute adjudicators come from a separate trusted `DisputeAdjudicatorContext` and must differ from both appellant and original reviewer. Never reuse the ordinary reviewer identity implicitly.
- Persist dispute evidence as Document IDs only. Resolve with an explicit `UPHELD`, `OVERTURNED`, or `REMANDED` outcome and append a versioned resolution outbox event in the same Foundation UnitOfWork.
- A dispute outcome must not silently rewrite submission review state, complete assignments, or create Finance payables. Host workflow handles any permitted follow-up; Finance remains responsible for money and settlement.
- Document/Media owns evidence binaries; store document references only.
- Finance owns reward money, escrow/holds, payables, settlement, payouts, refunds, and ledger entries. Crowdsource owns reward eligibility decisions/references, not a wallet.
- Project/Workforce integrations are optional ports. Gamelan may orchestrate workflows but must not contain domain invariants.
- Do not add cross-capability foreign keys for Party, Document, Finance, or Gamelan identifiers.

## Modules
- numou-crowdsource-domain: pure campaign, task, and submission domain.
- numou-crowdsource-application: reactive use cases, outbox dispatch orchestration, and outbound ports.
- numou-crowdsource-postgres-schema: versioned PostgreSQL migrations.
- numou-crowdsource-postgres-adapter: Hibernate Reactive Panache campaign, task, assignment, submission, and outbox adapters.
- numou-crowdsource-quarkus: CDI composition of application services with the PostgreSQL adapters and Core Foundation transaction implementation; includes Testcontainers-backed application-service integration tests.

## Persistence adapter status
- Campaign and task repositories use tenant-scoped composite keys.
- Assignment claims serialize tenant/idempotency-key retries with a transaction-scoped PostgreSQL advisory lock, then lock the tenant-scoped task row before checking active capacity.
- Submission persistence stores Document IDs as JSONB references and scopes lookups by the tenant-composite key.
- Dispute persistence uses tenant-composite keys, tenant-scoped pessimistic locks, one-active-appeal uniqueness across `OPEN`/`UNDER_REVIEW`, and versioned opened/withdrawn/resolved outbox events.
- Reward eligibility writes a versioned JSONB outbox event with a deterministic event ID and tenant-scoped idempotency key.
- Outbox dispatch claims bounded batches with `FOR UPDATE SKIP LOCKED`, persists worker leases, recovers expired leases, and supports tenant-scoped publish/failure acknowledgements. The application dispatcher uses bounded retry backoff and dead-letters after 12 failures; the host must provide the transport publisher.
- All adapters participate in the caller's Foundation UnitOfWork. No adapter opens or commits a separate transaction.
- Adapter code and mappings have not yet been verified by a Maven build or live PostgreSQL integration suite. Do not claim production readiness until those gates pass.
- The outbox publisher is an explicit host port, not a Crowdsource-owned broker integration. Delivery is at-least-once; deduplicate by event ID and keep transport calls outside database transactions.

## Quality gates
Test lifecycle invariants, tenant isolation, task-capacity races, duplicate commands, review replay, rollback, and reward handoff recovery. Never claim tests/builds passed unless run.


## PostgreSQL integration tests
- Keep schema tests running against a real PostgreSQL Testcontainers instance, not H2.
- Test migration application, composite tenant foreign keys, active assignment/idempotency uniqueness, tenant-scoped outbox idempotency, and transaction rollback across submission plus outbox.
- Run `mvn -pl numou-crowdsource-quarkus -am test` with Java 21 and Docker.
- Testcontainers may skip when Docker is unavailable; report that as skipped, not passed.
- Schema integration tests do not replace Quarkus/Hibernate Reactive adapter tests or multi-connection concurrency tests.
Test lifecycle invariants, tenant isolation, task-capacity races, duplicate commands, review replay, approval/outbox rollback, optimistic concurrency, and reward handoff recovery. Never claim tests/builds passed unless run.


## Quarkus/Hibernate Reactive adapter tests
- `CrowdsourceReactiveAdapterTest` boots the Quarkus application against a PostgreSQL 16 Testcontainers instance and applies the production Flyway migration before startup.
- It verifies SubmissionRepositoryAdapter JSONB evidence-reference round-tripping, tenant-scoped lookup isolation, reward eligibility outbox JSONB persistence/idempotent replay, concurrent capacity-one claims, concurrent same-key claim retries, due CLAIMED assignment expiry while preserving future and SUBMITTED work, and transaction rollback when a reward-outbox append conflicts.
- The rollback test drives the persistence adapters in one transaction; application-service-level review integration and concurrent review/optimistic-lock behavior remain explicit quality gates.
- These tests are separate from `CrowdsourcePostgresSchemaTest`; both suites use PostgreSQL, not H2.
- Run with `mvn -pl numou-crowdsource-quarkus -am test`, Java 21, Docker, and resolvable Numou Core/Foundation snapshot artifacts.
- Do not claim tests passed until Maven and Docker-backed tests have actually run.


## Application-service integration boundary
- SubmissionApplicationService remains framework-neutral. Its production composition and service-level approval/rollback tests live in `numou-crowdsource-quarkus`, not in the lower-level PostgreSQL adapter test module.
- Application-service integration tests must exercise production wiring for Foundation ExecutionContextProvider, Crowdsource ParticipantContext and ReviewerContext, and the Core Foundation UnitOfWork.
- Do not add a test-only UnitOfWork that reimplements the production transaction boundary. The Quarkus composition tests must inject and exercise Core's actual PgUnitOfWork.
- Party IDs must come from trusted identity context, not Foundation ActorId unless an explicit validated mapping contract exists.

- Submission resubmission must preserve participant content as immutable revision snapshots. Persist the initial submission and each strictly incremented revision to `crowd_submission_revision` in the same Foundation UnitOfWork as the current submission projection. Review-only updates must not append another content revision. Enforce `(tenant_id, submission_id, revision_number)` uniqueness and tenant-composite foreign keys; never update/delete prior snapshots.
- Resubmission must lock the tenant-scoped submission row before checking `REVISION_REQUESTED` and incrementing the revision number. The database uniqueness constraint remains the final concurrency guard. Keep review history correlated to the same revision number; do not treat the mutable current submission row as historical evidence.
- Review decisions must load the submission through `findForReviewByTenantAndId` inside the active Foundation UnitOfWork. PostgreSQL must acquire a pessimistic write lock on the tenant-composite submission row before domain review validation; do not use an unlocked read followed by save for review decisions.
- Keep optimistic `row_version` as a secondary stale-write safeguard even when the normal review path takes a pessimistic lock.


## Quarkus composition module

- `numou-crowdsource-quarkus` is the production CDI composition boundary; keep application services framework-neutral.
- It produces the campaign, task participation, submission, dispute/appeal, outbox dispatch, and dead-letter operations services from repository/outbox ports. The host must provide `OutboxOperationsAuthorization` for dead-letter inspection and replay.
- Reuse Core's `numou-aggregate-persistence` `PgUnitOfWork` CDI bean. Do not add a Crowdsource-local UnitOfWork implementation or test-only transaction substitute.
- The host must supply trusted CDI implementations of Foundation `ExecutionContextProvider`, Crowdsource `ParticipantContext` and `ReviewerContext`, `DisputeAdjudicatorContext`, and `DisputePolicy`.
- Do not provide anonymous/default tenant or Party identity beans. Missing trust-boundary dependencies should fail application startup.
- Never infer a Party ID from Foundation `ActorId`, an unverified request header, or a user-controlled field.
- The composition module must not own authentication, authorization policy, Party identity persistence, or transaction semantics.
- The Quarkus composition module includes application-service approval, rollback, and competing-review tests using the production CDI composition and Core `PgUnitOfWork`. They are authored but unexecuted; treat successful Java 21 Maven compilation and Docker-backed execution as required quality gates.


## Outbox delivery rules

- Apply V2 before using dispatch leasing, V3 before using replay audit fields, V4 before review-history persistence, and V5 before immutable submission-revision snapshots; V1 remains the transactional append schema.
- Apply migrations in order. V5 (immutable submission revision snapshots) is introduced by PR #17 and is a prerequisite for this branch's V6 dispute migration; do not merge/deploy V6 before V5 is merged and applied. V6 adds dispute storage. V7 aligns the dispute lifecycle constraint and active-appeal index with the `UNDER_REVIEW` state. V1 remains the transactional append schema.
- Resolve one tenant from the trusted Foundation execution context per dispatch invocation. Claim rows in a short UnitOfWork using both `tenant_id = :tenantId` and `FOR UPDATE SKIP LOCKED`, then persist a durable lease. A lease expires and can be reclaimed after worker failure. Do not add a global tenant sweep.
- Never call an external broker/HTTP transport while holding the database transaction used to claim rows.
- Acknowledge, retry, and dead-letter only when the supplied worker ID still owns the lease; include tenant ID in every state mutation.
- Delivery is at-least-once. Stable event IDs are the consumer deduplication key; do not claim exactly-once delivery.
- The host provides `OutboxEventPublisher` and `OutboxOperationsAuthorization`. There is no permissive authorization fallback. Crowdsource owns the event contract and dispatch policy, not broker credentials, topology, or Finance settlement.
- Automatic retry uses bounded exponential backoff and dead-letters after 12 failed attempts. Apply V3 before using the replay audit fields. `OutboxDeadLetterApplicationService` lists and replays events only within the current trusted tenant; inspect and replay permissions are separate host-owned checks. Replay is conditional on dead-letter state and records an opaque authenticated operator reference plus replay count/time audit fields.
- Adapter tests verify that concurrent claims and lease recovery remain within the requested tenant; composition tests invoke the dispatcher using the current trusted tenant and Core UnitOfWork. These tests are authored but unexecuted. Require Java 21, Docker, resolvable Numou Core snapshots, Maven compilation, and PostgreSQL-backed tests before production use.
## Assignment expiry worker

- `AssignmentExpiryApplicationService` is a framework-neutral batch use case using the Foundation UnitOfWork and current trusted tenant from ExecutionContextProvider.
- The repository selects only `CLAIMED` rows with `expires_at <= now` for that tenant, ordered by expiry and locked using `FOR UPDATE SKIP LOCKED`.
- Save the domain `expire(now)` transition in the same transaction as selection. Domain code rejects early expiry.
- Never expire `SUBMITTED` assignments automatically; they remain capacity-consuming until a review decision resolves them.
- The host scheduler is responsible for iterating tenants through trusted execution contexts. Do not add a global tenant enumeration shortcut or default tenant.
- Batch size is bounded to 500. Ensure repeated invocations are safe: committed rows leave the `CLAIMED` selection set.
- The expiry worker tests are authored but not executed. Require the Java 21 Maven build and PostgreSQL/Testcontainers suites before production use.
