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
- Participant/reviewer Party identities come from trusted identity context ports; Core ActorId is not assumed to be a Party ID.
- Participants can release their own CLAIMED assignment through the application service. Release is tenant-scoped, verifies the authenticated Party ID, locks the assignment row, and persists RELEASED in the caller's Foundation UnitOfWork. Repeated release is idempotent; SUBMITTED, COMPLETED, and EXPIRED assignments cannot be released. RELEASED assignments no longer consume capacity under the existing active-status index.

## PostgreSQL schema and adapters
The numou-crowdsource-postgres-schema module packages Flyway-compatible migrations under db/migration. V1 defines tenant-composite primary/foreign keys, lifecycle checks, task capacity metadata, active-assignment uniqueness, tenant-scoped idempotency, submission evidence references, and a transactional outbox table.

Implemented Hibernate Reactive Panache adapters:
- Campaign and task persistence use tenant-scoped composite keys.
- Assignment claiming uses a transaction-scoped PostgreSQL advisory lock for tenant-wide idempotency, followed by a pessimistic task-row lock before capacity checks.
- Assignment lifecycle changes can acquire a pessimistic lock on the tenant-composite assignment key before transition.
- Submission persistence maps evidence Document IDs to JSONB references and uses the schema's tenant-composite key.
- Reward eligibility appends a versioned JSONB outbox event with a deterministic event ID and tenant-scoped idempotency key. Replays of the same approved submission are idempotent.

Important adapter invariants:
- Claiming must lock the tenant-scoped task row (or use an equivalent atomic capacity reservation) inside the active Foundation UnitOfWork transaction, then count capacity-consuming assignments and insert. Never implement capacity as an unlocked count-then-insert.
- Expired assignments must be transitioned to EXPIRED before they are excluded from capacity. The partial unique index intentionally treats CLAIMED and SUBMITTED as capacity-consuming until a state transition is committed.
- Check an idempotency key before creating a new assignment. A retry with the same key returns the original result; reuse of the key for a different command is a conflict.
- Outbox idempotency is tenant-scoped. Reward eligibility uses a stable key derived from the approved submission and writes in the same transaction as review/assignment updates.
- All queries and updates must include tenant ID. Composite keys prevent accidental cross-tenant foreign-key relationships.
- row_version columns provide optimistic concurrency; stale writes must fail rather than overwrite newer state.
- Party, Document, Finance, and Gamelan remain external capability references; there are deliberately no cross-capability foreign keys.

The adapters join the caller's Foundation UnitOfWork and do not create their own transaction. Approval saves the completed assignment and reviewed submission before appending the reward-eligibility event; a failure in any operation must roll back all three writes. Finance remains responsible for converting eligibility into a payable and for all subsequent settlement.

## Assignment expiry worker
`AssignmentExpiryApplicationService.expireDue(batchSize, now)` expires due, unsubmitted CLAIMED assignments for the current tenant inside the Foundation UnitOfWork. The PostgreSQL adapter selects rows ordered by expiry using `FOR UPDATE SKIP LOCKED`, so concurrent workers can process disjoint batches. The transition is committed before those assignments stop consuming task capacity. SUBMITTED assignments are deliberately excluded; review must resolve them. The host scheduler must establish a trusted tenant execution context and invoke the worker per tenant; Crowdsource does not run an unscoped cross-tenant sweep.

## Next slices
1. Add resubmission after revision with append-only review history.
2. Add dispute/appeal lifecycle and moderation safeguards.
3. Add operational reporting and worker observability for expiry/recovery.

## Verification
Run with Java 21 and Docker available:

```bash
mvn -pl numou-crowdsource-quarkus -am test
```

The PostgreSQL and Quarkus Testcontainers suites are authored but have not yet been executed in this environment. Keep the production adapter provisional until compilation and live PostgreSQL tests pass. The host must provide trusted Foundation tenant context and participant/reviewer Party identity providers; no default tenant or identity fallback is permitted.
