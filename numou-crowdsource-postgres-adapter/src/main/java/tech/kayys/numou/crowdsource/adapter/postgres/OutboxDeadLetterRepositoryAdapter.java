package tech.kayys.numou.crowdsource.adapter.postgres;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.DeadLetterOutboxEntry;
import tech.kayys.numou.crowdsource.application.port.OutboxDeadLetterRepository;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** PostgreSQL tenant-scoped dead-letter inspection and replay adapter. */
@ApplicationScoped
public class OutboxDeadLetterRepositoryAdapter implements OutboxDeadLetterRepository {
    @Override
    public Uni<List<DeadLetterOutboxEntry>> findDeadLettered(TenantId tenantId, Instant before, int limit) {
        if (tenantId == null) return Uni.createFrom().failure(new IllegalArgumentException("tenantId is required"));
        if (limit < 1 || limit > 200) return Uni.createFrom().failure(new IllegalArgumentException("limit must be between 1 and 200"));

        String sql = before == null ? """
                SELECT * FROM crowd_outbox_event
                 WHERE tenant_id = :tenantId
                   AND dead_lettered_at IS NOT NULL
                   AND published_at IS NULL
                 ORDER BY dead_lettered_at DESC, id
                 LIMIT :limit
                """ : """
                SELECT * FROM crowd_outbox_event
                 WHERE tenant_id = :tenantId
                   AND dead_lettered_at IS NOT NULL
                   AND published_at IS NULL
                   AND dead_lettered_at < :before
                 ORDER BY dead_lettered_at DESC, id
                 LIMIT :limit
                """;
        return Panache.getSession().onItem().transformToUni(session -> {
            var query = session.createNativeQuery(sql, OutboxEventEntity.class)
                    .setParameter("tenantId", tenantId.value())
                    .setParameter("limit", limit);
            if (before != null) query.setParameter("before", before);
            return query.getResultList();
        }).onItem().transform(rows -> rows.stream().map(OutboxDeadLetterRepositoryAdapter::toEntry).toList());
    }

    @Override
    public Uni<Void> replay(TenantId tenantId, UUID eventId, String operatorReference, Instant replayedAt) {
        if (tenantId == null) return Uni.createFrom().failure(new IllegalArgumentException("tenantId is required"));
        if (eventId == null) return Uni.createFrom().failure(new IllegalArgumentException("eventId is required"));
        if (operatorReference == null || operatorReference.isBlank() || operatorReference.length() > 160)
            return Uni.createFrom().failure(new IllegalArgumentException("operatorReference must contain 1 to 160 characters"));
        if (replayedAt == null) return Uni.createFrom().failure(new IllegalArgumentException("replayedAt is required"));

        return Panache.getSession().onItem().transformToUni(session ->
                session.createNativeQuery("""
                        UPDATE crowd_outbox_event
                           SET dead_lettered_at = NULL,
                               available_at = :replayedAt,
                               attempt_count = 0,
                               claimed_by = NULL,
                               claimed_until = NULL,
                               replay_count = replay_count + 1,
                               last_replayed_at = :replayedAt,
                               last_replayed_by = :operatorReference
                         WHERE tenant_id = :tenantId
                           AND id = :eventId
                           AND dead_lettered_at IS NOT NULL
                           AND published_at IS NULL
                        """)
                        .setParameter("replayedAt", replayedAt)
                        .setParameter("operatorReference", operatorReference)
                        .setParameter("tenantId", tenantId.value())
                        .setParameter("eventId", eventId)
                        .executeUpdate()
                        .onItem().transformToUni(updated -> updated == 1
                                ? Uni.createFrom().voidItem()
                                : Uni.createFrom().failure(new IllegalStateException(
                                        "Dead-lettered event was not found for the current tenant"))));
    }

    private static DeadLetterOutboxEntry toEntry(OutboxEventEntity event) {
        return new DeadLetterOutboxEntry(event.id, TenantId.of(event.tenantId), event.aggregateType,
                event.aggregateId, event.eventType, event.eventVersion, event.payload, event.occurredAt,
                event.attemptCount, event.lastError, event.deadLetteredAt, event.replayCount,
                event.lastReplayedAt, event.lastReplayedBy);
    }
}
