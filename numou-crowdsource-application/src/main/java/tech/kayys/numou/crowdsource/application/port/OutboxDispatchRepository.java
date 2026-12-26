package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/**
 * Lease and completion operations for at-least-once outbox delivery.
 * Every method participates in the caller's Foundation UnitOfWork.
 */
public interface OutboxDispatchRepository {
    Uni<List<OutboxMessage>> claimDue(TenantId tenantId, String workerId, Instant now, Instant leaseUntil, int limit);

    Uni<Void> markPublished(TenantId tenantId, UUID eventId, String workerId, Instant publishedAt);

    Uni<Void> markFailed(TenantId tenantId, UUID eventId, String workerId,
            Instant nextAttemptAt, String error, Instant deadLetteredAt);
}
