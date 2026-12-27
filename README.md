# Numou Crowdsource

Standalone Numou capability for campaign-based crowdsourcing, task participation, evidence submission, review, and reward eligibility.

## Core/Foundation reuse
- Use Numou Core's Foundation ExecutionContextProvider for trusted tenant and execution metadata. Do not introduce a Crowdsource-local TenantContext.
- Use Foundation's canonical TenantId throughout domain aggregates, application use cases, repository contracts, and integration ports.
- Use Foundation's reactive UnitOfWork and Mutiny Uni end-to-end. Do not block or create a local transaction abstraction.
- Repository ports retain explicit typed TenantId parameters. Persistence queries must include tenant predicates.

## Ownership boundaries
- Crowdsource owns campaigns, task definitions, participation/assignment, submissions, review decisions, disputes, and reward eligibility references.
- Party/Identity owns participant and campaign-owner identities. Persist Party IDs, not duplicate user profiles.
- Document/Media owns uploaded evidence and attachments. Store document identifiers, not binary payloads.
- Finance owns reward money, escrow/holds, payables, settlement, payout, refunds, and reconciliation. Crowdsource emits approved reward obligations/references only.
- Gamelan may orchestrate long-running workflows; domain invariants remain in Crowdsource.

## Submission review and revision lifecycle
- A submission keeps one stable ID across revision attempts; revisionNumber begins at 1 and increments only on successful resubmission.
- Review decisions are append-only in crowd_submission_review, uniquely keyed by tenant, submission, and revision. Each decision records reviewer Party ID, decision, feedback, and timestamp.
- A REVISION_REQUESTED decision requires actionable feedback. The current submission returns to SUBMITTED only through the authenticated participant's resubmit use case; a reviewer cannot immediately decide the same revision again.
- Resubmission replaces the evidence Document ID list and response text, clears current reviewer fields, updates submittedAt, and increments revisionNumber. Historical review rows preserve prior reviewer feedback and decision.
- Resubmission is rejected at or after the task closesAt. Evidence binaries remain owned by Document/Media.
- The review-history insert and current submission update run in the same Foundation UnitOfWork transaction. A failed write must roll back both.
- Approval continues to complete the participant assignment and append Finance-facing reward eligibility in the same transaction. Revision requests do not complete the assignment or trigger Finance events.

## PostgreSQL schema and adapters
Flyway migrations are packaged in numou-crowdsource-postgres-schema. V1 establishes tenant-composite aggregate keys and constraints; V2/V3 evolve outbox dispatch and replay audit; V4 adds revision numbers and immutable review history.
The Hibernate Reactive adapter joins the caller's Foundation UnitOfWork. Tenant scope is enforced in repository operations and review history uses a composite tenant/submission foreign key. Production database roles should grant application code INSERT/SELECT on review history, not UPDATE/DELETE.

## Verification
Run with Java 21, Docker, and resolvable Numou Core/Foundation artifacts:

```bash
mvn -pl numou-crowdsource-quarkus -am test
```

Maven compilation and live PostgreSQL/Testcontainers verification are still required before treating these adapters as production-ready. The host must supply trusted tenant context and participant/reviewer Party identity providers; no default tenant or identity fallback is permitted.
