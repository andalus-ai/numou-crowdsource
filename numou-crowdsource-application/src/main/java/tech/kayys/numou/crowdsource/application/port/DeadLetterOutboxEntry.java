package tech.kayys.numou.crowdsource.application.port;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** Read-only operational view of an event that exhausted its automatic delivery attempts. */
public record DeadLetterOutboxEntry(
        UUID id,
        TenantId tenantId,
        String aggregateType,
        UUID aggregateId,
        String eventType,
        int eventVersion,
        Map<String, Object> payload,
        Instant occurredAt,
        int attemptCount,
        String lastError,
        Instant deadLetteredAt,
        int replayCount,
        Instant lastReplayedAt,
        String lastReplayedBy) {
    public DeadLetterOutboxEntry {
        if (id == null || tenantId == null || aggregateId == null || occurredAt == null || deadLetteredAt == null)
            throw new IllegalArgumentException("Dead-letter identity and timestamps are required");
        if (aggregateType == null || aggregateType.isBlank() || eventType == null || eventType.isBlank())
            throw new IllegalArgumentException("Aggregate and event types are required");
        if (eventVersion < 1 || attemptCount < 0 || replayCount < 0)
            throw new IllegalArgumentException("Invalid event version or delivery counters");
        payload = Map.copyOf(payload);
    }
}
