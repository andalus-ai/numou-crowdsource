# Numou Crowdsource

Standalone Numou capability for campaign-based crowdsourcing, task participation, evidence submission, review, and reward eligibility.

## Core/Foundation reuse
- Use Numou Core's numou-foundation-application ExecutionContextProvider for trusted tenant and execution metadata. Do not introduce a Crowdsource-local TenantContext.
- Use Foundation's canonical TenantId throughout domain aggregates, application use cases, repository contracts, and integration ports. Serialize it only at external/persistence boundaries.
- Keep the static numou-foundation-adapter TenantContext at legacy/infrastructure edges only; application services depend on ExecutionContextProvider.
- Crowdsource repositories accept explicit TenantId parameters and must enforce tenant predicates. Foundation's TenantScopedRepository is designed for AggregateRoot/TenantAware entities with execution-context-scoped lookups; do not force current immutable record aggregates into that inheritance model merely to reuse the interface.
- Use Foundation's reactive UnitOfWork and Mutiny Uni end-to-end. Do not block, await, or wrap reactive contracts in synchronous aliases.

## Ownership boundaries
- Crowdsource owns campaigns, task definitions, participation/assignment, submissions, review decisions, disputes (later slice), and reward eligibility references.
- Party/Identity owns participant and campaign-owner identities. Persist Party IDs, not duplicate user profiles.
- Document/Media owns uploaded evidence and attachments. Store document identifiers, not binary payloads.
- Finance owns reward money, escrow/holds, payables, settlement, payout, refunds, and reconciliation. Crowdsource emits approved reward obligations/references; it does not implement a wallet or payment ledger.
- Project/Workforce may provide task execution or skills context through ports. Gamelan may orchestrate long-running workflows; domain invariants remain synchronous and testable here.

## Implemented workflow foundation
- CrowdTaskAssignment models capacity-consuming claims and claim/submission/completion/release/expiry states.
- Campaign, task participation, submission, and review use cases execute through Foundation UnitOfWork and return Mutiny Uni.
- Repository and reward eligibility outbox ports are reactive. Outbox writes must complete inside the same active UnitOfWork as submission and assignment changes.
- Participant/reviewer Party identities continue to come from trusted identity context ports; Core ActorId is not assumed to be a Party ID.

## Adapter contracts that must be honored
- claimAtomically must use the active transaction, lock or atomically update task capacity, enforce active-assignment uniqueness, and persist idempotency keys. A count-then-insert implementation is not safe under concurrency.
- All repository operations must include typed tenant predicates. Missing cross-tenant records must appear as not found.
- Reward eligibility outbox records must be versioned, deduplicated by submission ID, and written in the same transaction as approval. Its returned Uni must represent completion of the durable append.

## Next slices
1. PostgreSQL persistence, migrations, constraints, optimistic locking, and canonical reliability outbox/idempotency integration.
2. Resubmission after revision, assignment expiry/release workers, and dispute/appeal lifecycle.
3. Integration tests for tenant isolation, capacity races, duplicate requests, review replay, and reward handoff recovery.
