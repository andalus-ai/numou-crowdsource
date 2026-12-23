# Repository Guidance

## Purpose
This repository owns the standalone Numou Crowdsource capability: campaigns, task participation, evidence submissions, reviews, disputes, and reward eligibility.

## Architecture rules
- Keep domain code framework-free. Separate domain, application ports/use cases, and infrastructure adapters.
- Resolve tenant and actor from trusted authentication context; never authorize from caller-supplied tenant IDs.
- Enforce tenant predicates in every persistence query. Use optimistic concurrency for capacity and lifecycle changes.
- Commands that may be retried require idempotency. Persist integration events through a transactional outbox.
- Party/Identity owns participant and campaign-owner identity; store Party references, not duplicate profiles.
- Document/Media owns evidence binaries; store document references only.
- Finance owns reward money, escrow/holds, payables, settlement, payouts, refunds, and ledger entries. Crowdsource owns reward eligibility decisions/references, not a wallet.
- Project/Workforce integrations are optional ports. Gamelan may orchestrate workflows but must not contain domain invariants.
- Prefer existing Numou services and contracts before creating parallel capabilities.

## Modules
- numou-crowdsource-domain: pure campaign, task, and submission domain.
- numou-crowdsource-application: use cases and outbound ports.
- numou-crowdsource-infrastructure: persistence, messaging, and integrations (add when implemented).

## Quality gates
Test lifecycle invariants, tenant isolation, task-capacity races, duplicate commands, review replay, and reward handoff recovery. Keep API/event contracts versioned. Never claim tests/builds passed unless run.
