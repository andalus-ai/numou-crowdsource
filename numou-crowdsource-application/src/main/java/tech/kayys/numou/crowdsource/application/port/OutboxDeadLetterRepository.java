package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** Tenant-scoped inspection and explicit replay of dead-lettered outbox events. */
public interface OutboxDeadLetterRepository {
    Uni<List<DeadLetterOutboxEntry>> findDeadLettered(TenantId tenantId, Instant before, int limit);

    /** Requeues only a currently dead-lettered event and records the trusted operator reference. */
    Uni<Void> replay(TenantId tenantId, UUID eventId, String operatorReference, Instant replayedAt);
}
