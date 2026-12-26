# Crowdsource Quarkus Composition

This module is the production CDI composition boundary for the framework-neutral Crowdsource application services.

## Provided beans

- `CampaignApplicationService`
- `TaskParticipationApplicationService`
- `SubmissionApplicationService`

The producers inject the existing repository and outbox ports implemented by `numou-crowdsource-postgres-adapter`. They do not duplicate application logic or persistence behavior.

## Required host beans

The host application must provide CDI beans for:

- Numou Core `ExecutionContextProvider`, resolving the trusted active execution context and tenant.
- Crowdsource `ParticipantContext`, resolving the authenticated participant's Party ID.
- Crowdsource `ReviewerContext`, resolving the authenticated reviewer's Party ID and authorization context.
- Crowdsource `OutboxEventPublisher`, implementing the host's transport delivery with idempotency by stable event ID.
- Crowdsource `OutboxOperationsAuthorization`, enforcing separate tenant-scoped inspect and replay permissions and returning an opaque authenticated operator reference for replay audit.

No default, anonymous, header-derived, or ActorId-to-Party fallback is installed. If the host has not supplied these trust boundaries, CDI startup should fail rather than silently run with an invented identity.

## Transaction boundary

The module reuses Core's `numou-aggregate-persistence` `PgUnitOfWork` CDI bean, which implements Foundation `UnitOfWork` with Hibernate Reactive Panache `Panache.withTransaction`. The Crowdsource adapters join that caller-owned transaction; they do not open nested transactions.

This composition module requires a Quarkus 4.0.2 host using Hibernate Reactive Panache and the matching Numou Core snapshot artifacts.

## Scope

This module only wires existing use cases and adapters. It does not own authentication, Party identity, tenant resolution, authorization policy, transaction semantics, or domain invariants.


## Outbox operational services

The module composes `OutboxDispatchService` and `OutboxDeadLetterApplicationService`. Dead-letter inspection and replay require the host's `OutboxOperationsAuthorization`; no permissive default is included. The host remains responsible for exposing these operations through its authenticated administrative interface. Replay writes an operator reference as opaque audit metadata and does not assume that reference is a Party ID.
