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
- Expired assignments remain capacity-consuming until their state is transitioned to EXPIRED. Never infer expiration only from a timestamp in one query while leaving the row active.
- Use row_version for optimistic concurrency; reject stale writes rather than overwriting newer state.
- Party/Identity owns participant and campaign-owner identity; store Party references, not duplicate profiles.
- Document/Media owns evidence binaries; store document references only.
- Finance owns reward money, escrow/holds, payables, settlement, payouts, refunds, and ledger entries. Crowdsource owns reward eligibility decisions/references, not a wallet.
- Project/Workforce integrations are optional ports. Gamelan may orchestrate workflows but must not contain domain invariants.
- Do not add cross-capability foreign keys for Party, Document, Finance, or Gamelan identifiers.

## Modules
- numou-crowdsource-domain: pure campaign, task, and submission domain.
- numou-crowdsource-application: reactive use cases and outbound ports.
- numou-crowdsource-postgres-schema: versioned PostgreSQL migrations.
- numou-crowdsource-postgres-adapter: Hibernate Reactive Panache mappings and tenant-scoped campaign/task repository adapters.

## Persistence adapter status
- Campaign and task repositories are implemented with Hibernate Reactive Panache and the schema's `(tenant_id, id)` composite key.
- The adapter uses the Quarkus 4.0.2 BOM aligned with Numou Core.
- Assignment claims use a transaction-scoped PostgreSQL advisory lock for `(tenant, idempotency_key)`, then a `PESSIMISTIC_WRITE` lock on the tenant-scoped task row before checking active capacity.
- Assignment persistence is implemented; submission and outbox adapters remain outstanding.
- Do not claim full persistence coverage until PostgreSQL concurrency/integration tests are complete.

## Quality gates
Test lifecycle invariants, tenant isolation, task-capacity races, duplicate commands, review replay, rollback, and reward handoff recovery. Never claim tests/builds passed unless run.


## PostgreSQL integration tests
- Keep schema tests running against a real PostgreSQL Testcontainers instance, not H2.
- Test migration application, composite tenant foreign keys, active assignment/idempotency uniqueness, tenant-scoped outbox idempotency, and transaction rollback across submission plus outbox.
- Run `mvn -pl numou-crowdsource-postgres-adapter -am test` with Java 21 and Docker.
- Testcontainers may skip when Docker is unavailable; report that as skipped, not passed.
- Schema integration tests do not replace Quarkus/Hibernate Reactive adapter tests or multi-connection concurrency tests.
