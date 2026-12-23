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

## Next slices
1. Task participation/assignment, submission, review, and idempotent reward-eligibility events.
2. PostgreSQL persistence, migrations, tenant-scoped constraints, optimistic concurrency, and transactional outbox.
3. Integration tests for tenant isolation, capacity races, duplicate requests, review replay, and reward handoff recovery.
