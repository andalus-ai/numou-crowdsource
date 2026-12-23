# Numou Crowdsource

Standalone Numou capability for campaign-based crowdsourcing, task participation, evidence submission, review, and reward eligibility.

## Core/Foundation reuse
- Use Numou Core's numou-foundation-application ExecutionContextProvider for trusted tenant and execution metadata. Do not introduce a Crowdsource-local TenantContext.
- Use Foundation's canonical TenantId throughout domain aggregates, application use cases, repository contracts, and integration ports. Serialize it only at external/persistence boundaries.
- Keep the static numou-foundation-adapter TenantContext at legacy/infrastructure edges only; application services depend on ExecutionContextProvider.
- Crowdsource repositories currently accept explicit TenantId parameters and must enforce tenant predicates. Foundation's TenantScopedRepository is designed for AggregateRoot/TenantAware entities with execution-context-scoped lookups; do not force the current immutable record aggregates into that inheritance model merely to reuse the interface.
- Prefer Core's Foundation transaction, event, reliability, idempotency, and outbox contracts where their semantics fit. Do not create synchronous aliases for reactive Core contracts; adapt use cases and adapters deliberately.

## Ownership boundaries
- Crowdsource owns campaigns, task definitions, participation/assignment, submissions, review decisions, disputes (later slice), and reward eligibility references.
- Party/Identity owns participant and campaign-owner identities. Persist Party IDs, not duplicate user profiles.
- Document/Media owns uploaded evidence and attachments. Store document identifiers, not binary payloads.
- Finance owns reward money, escrow/holds, payables, settlement, payout, refunds, and reconciliation. Crowdsource emits approved reward obligations/references; it does not implement a wallet or payment ledger.
- Project/Workforce may provide task execution or skills context through ports. Gamelan may orchestrate long-running workflows; domain invariants remain synchronous and testable here.

## Initial domain
CrowdCampaign models tenant-owned campaign lifecycle; CrowdTask models bounded work, capacity, time window, and reward-policy reference; CrowdSubmission stores participant responses and Document references with explicit review state. All tenant ownership uses Foundation TenantId. Application adapters must derive tenant scope from the canonical execution context; cross-tenant lookups behave as not-found.

## Implemented workflow foundation
- CrowdTaskAssignment models capacity-consuming claims and claim/submission/completion/release/expiry states.
- TaskParticipationApplicationService resolves tenant through Numou Core's ExecutionContextProvider, resolves participant Party identity through a trusted identity port, and delegates capacity-safe, idempotent claiming to AssignmentRepository.claimAtomically.
- SubmissionApplicationService accepts evidence references, enforces assignment ownership, supports reviewer decisions from trusted reviewer context, and appends approved reward eligibility through a transactional outbox port.
- TransactionBoundary currently remains a Crowdsource-local synchronous seam. Core's UnitOfWork is reactive (Uni-based), so adoption requires a deliberate reactive use-case and adapter migration rather than a misleading type alias.

## Adapter contracts that must be honored
- claimAtomically must lock or atomically update the task capacity counter, enforce active-assignment uniqueness, and persist idempotency keys. A count-then-insert implementation is not safe under concurrency.
- All repository operations must include typed tenant predicates. Missing cross-tenant records must appear as not found.
- Reward eligibility outbox records must be versioned, deduplicated by submission ID, and written in the same transaction as approval.

## Next slices
1. Migrate application use cases and persistence adapters to Core's reactive UnitOfWork semantics.
2. PostgreSQL persistence, migrations, constraints, optimistic locking, and canonical reliability outbox/idempotency integration.
3. Resubmission after revision, assignment expiry/release workers, and dispute/appeal lifecycle.
4. Integration tests for tenant isolation, capacity races, duplicate requests, review replay, and reward handoff recovery.
