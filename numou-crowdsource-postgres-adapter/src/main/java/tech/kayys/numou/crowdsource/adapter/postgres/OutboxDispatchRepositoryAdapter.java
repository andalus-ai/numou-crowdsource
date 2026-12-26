package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.OutboxDispatchRepository;
import tech.kayys.numou.crowdsource.application.port.OutboxMessage;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** PostgreSQL lease/ack adapter. All methods join the caller's Foundation UnitOfWork. */
@ApplicationScoped
public class OutboxDispatchRepositoryAdapter implements OutboxDispatchRepository {
    private final OutboxPanacheRepository repository;

    public OutboxDispatchRepositoryAdapter(OutboxPanacheRepository repository) {
        this.repository = repository;
    }

    @Override
    public Uni<List<OutboxMessage>> claimDue(TenantId tenantId, String workerId, Instant now, Instant leaseUntil, int limit) {
        if (tenantId == null) {
            return Uni.createFrom().failure(new IllegalArgumentException("tenantId is required"));
        }
        if (workerId == null || workerId.isBlank()) {
            return Uni.createFrom().failure(new IllegalArgumentException("workerId is required"));
        }
        if (limit < 1 || limit > 500) {
            return Uni.createFrom().failure(new IllegalArgumentException("limit must be between 1 and 500"));
        }
        if (leaseUntil == null || now == null || !leaseUntil.isAfter(now)) {
            return Uni.createFrom().failure(new IllegalArgumentException("leaseUntil must be after now"));
        }

        String sql = """
                WITH due AS (
                    SELECT id
                    FROM crowd_outbox_event
                    WHERE tenant_id = :tenantId
                      AND published_at IS NULL
                      AND dead_lettered_at IS NULL
                      AND available_at <= :now
                      AND (claimed_until IS NULL OR claimed_until <= :now)
                    ORDER BY occurred_at, id
                    LIMIT :batchLimit
                    FOR UPDATE SKIP LOCKED
                )
                UPDATE crowd_outbox_event event
                   SET claimed_by = :workerId,
                       claimed_until = :leaseUntil
                  FROM due
                 WHERE event.id = due.id
                   AND event.tenant_id = :tenantId
                RETURNING event.*
                """;
        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery(sql, OutboxEventEntity.class)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("now", now)
                        .setParameter("batchLimit", limit)
                        .setParameter("workerId", workerId)
                        .setParameter("leaseUntil", leaseUntil)
                        .getResultList())
                .onItem().transform(rows -> rows.stream().map(OutboxDispatchRepositoryAdapter::toMessage).toList());
    }

    @Override
    public Uni<Void> markPublished(TenantId tenantId, UUID eventId, String workerId, Instant publishedAt) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery("""
                        UPDATE crowd_outbox_event
                           SET published_at = :publishedAt,
                               claimed_by = NULL,
                               claimed_until = NULL,
                               last_error = NULL
                         WHERE tenant_id = :tenantId
                           AND id = :eventId
                           AND claimed_by = :workerId
                           AND published_at IS NULL
                           AND dead_lettered_at IS NULL
                        """)
                        .setParameter("publishedAt", publishedAt)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("eventId", eventId)
                        .setParameter("workerId", workerId)
                        .executeUpdate()
                        .onItem().transformToUni(updated -> updated == 1
                                ? Uni.createFrom().voidItem()
                                : Uni.createFrom().failure(new IllegalStateException(
                                        "Outbox lease is not owned by this worker or event is no longer pending"))));
    }

    @Override
    public Uni<Void> markFailed(TenantId tenantId, UUID eventId, String workerId,
            Instant nextAttemptAt, String error, Instant deadLetteredAt) {
        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery("""
                        UPDATE crowd_outbox_event
                           SET attempt_count = attempt_count + 1,
                               available_at = :nextAttemptAt,
                               last_error = :error,
                               dead_lettered_at = :deadLetteredAt,
                               claimed_by = NULL,
                               claimed_until = NULL
                         WHERE tenant_id = :tenantId
                           AND id = :eventId
                           AND claimed_by = :workerId
                           AND published_at IS NULL
                           AND dead_lettered_at IS NULL
                        """)
                        .setParameter("nextAttemptAt", nextAttemptAt)
                        .setParameter("error", error)
                        .setParameter("deadLetteredAt", deadLetteredAt)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("eventId", eventId)
                        .setParameter("workerId", workerId)
                        .executeUpdate()
                        .onItem().transformToUni(updated -> updated == 1
                                ? Uni.createFrom().voidItem()
                                : Uni.createFrom().failure(new IllegalStateException(
                                        "Outbox lease is not owned by this worker or event is no longer pending"))));
    }

    private static OutboxMessage toMessage(OutboxEventEntity event) {
        return new OutboxMessage(event.id, TenantId.of(event.tenantId), event.aggregateType,
                event.aggregateId, event.eventType, event.eventVersion, event.payload,
                event.occurredAt, event.attemptCount);
    }
}
