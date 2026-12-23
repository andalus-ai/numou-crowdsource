# Numou Crowdsource

Standalone Numou capability for campaign-based crowdsourcing, task participation, evidence submission, review, and reward eligibility.

## Ownership boundaries
- Crowdsource owns campaigns, task definitions, participation/assignment, submissions, review decisions, disputes (later slice), and reward eligibility references.
- Party/Identity owns participant and campaign-owner identities. Persist Party IDs, not duplicate user profiles.
- Document/Media owns uploaded evidence and attachments. Store document identifiers, not binary payloads.
- Finance owns reward money, escrow/holds, payables, settlement, payout, refunds, and reconciliation. Crowdsource emits approved reward obligations/references; it does not implement a wallet or payment ledger.
- Project/Workforce may provide task execution or skills context through ports. Gamelan may orchestrate long-running workflows; domain invariants remain synchronous and testable here.

## Initial domain
CrowdCampaign models tenant-owned campaign lifecycle; CrowdTask models bounded work, capacity, time window, and reward-policy reference; CrowdSubmission stores participant responses and Document references with explicit review state. All aggregates carry tenantId. Application adapters must derive tenant scope from trusted request context; cross-tenant lookups behave as not-found.

## Implemented workflow foundation
- `CrowdTaskAssignment` models capacity-consuming claims and claim/submission/completion/release/expiry states.
- `TaskParticipationApplicationService` resolves tenant and participant from trusted context and delegates capacity-safe, idempotent claiming to `AssignmentRepository.claimAtomically`.
- `SubmissionApplicationService` accepts evidence references, enforces assignment ownership, supports reviewer decisions from trusted reviewer context, and appends approved reward eligibility through a transactional outbox port.
- `TransactionBoundary` requires submission, assignment, and reward-outbox writes to commit or roll back together.

## Adapter contracts that must be honored
- `claimAtomically` must lock or atomically update the task capacity counter, enforce active-assignment uniqueness, and persist idempotency keys. A count-then-insert implementation is not safe under concurrency.
- All repository operations must include tenant predicates. Missing cross-tenant records must appear as not found.
- Reward eligibility outbox records must be versioned, deduplicated by submission ID, and written in the same transaction as approval.

## Next slices
1. PostgreSQL persistence, migrations, constraints, optimistic locking, and outbox publisher/inbox handling.
2. Resubmission after revision, assignment expiry/release workers, and dispute/appeal lifecycle.
3. Integration tests for tenant isolation, capacity races, duplicate requests, review replay, and reward handoff recovery.
