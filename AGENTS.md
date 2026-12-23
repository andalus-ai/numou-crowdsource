# Repository Guidance

## Purpose
This repository owns the standalone Numou Crowdsource capability: campaigns, task participation, evidence submissions, reviews, disputes, and reward eligibility.

## Architecture rules
- Keep domain code framework-free. Separate domain, application ports/use cases, and infrastructure adapters.
- Reuse Numou Core/Foundation contracts before adding local equivalents. Read the live Core module inventory and Maven ownership documents when selecting a shared contract.
- Application services use numou-foundation-application ExecutionContextProvider for trusted tenant and execution metadata. Do not add a parallel Crowdsource TenantContext or depend on the static adapter-level TenantContext from application code.
- Use Foundation's canonical TenantId in every tenant-owned domain object, application contract, and integration port. Convert to strings only at serialization/persistence boundaries.
- Keep explicit typed TenantId parameters on current repository ports and enforce tenant predicates. Do not force immutable records into AggregateRoot/TenantAware solely to adopt TenantScopedRepository.
- Use Foundation's reactive UnitOfWork directly. Application use cases and repository/outbox ports return Mutiny Uni; never block or add a synchronous transaction facade.
- Repository operations participating in a use case must join the active UnitOfWork transaction. Outbox completion must be part of that same transaction.
- Resolve participant/reviewer Party references through trusted identity integration; generic Core ActorId is execution attribution, not automatically a Party ID.
- Enforce tenant predicates in every persistence query. Use optimistic concurrency for capacity and lifecycle changes.
- Commands that may be retried require idempotency. Persist integration events through a transactional outbox.
- Party/Identity owns participant and campaign-owner identity; store Party references, not duplicate profiles.
- Document/Media owns evidence binaries; store document references only.
- Finance owns reward money, escrow/holds, payables, settlement, payouts, refunds, and ledger entries. Crowdsource owns reward eligibility decisions/references, not a wallet.
- Project/Workforce integrations are optional ports. Gamelan may orchestrate workflows but must not contain domain invariants.

## Modules
- numou-crowdsource-domain: pure campaign, task, and submission domain.
- numou-crowdsource-application: reactive use cases and outbound ports.
- numou-crowdsource-infrastructure: persistence, messaging, and integrations (add when implemented).

## Quality gates
Test lifecycle invariants, tenant isolation, task-capacity races, duplicate commands, review replay, and reward handoff recovery. Keep API/event contracts versioned. Never claim tests/builds passed unless run.
