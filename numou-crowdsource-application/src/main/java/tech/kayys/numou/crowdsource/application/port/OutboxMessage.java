package tech.kayys.numou.crowdsource.application.port;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** Immutable, versioned event envelope claimed from the transactional outbox. */
public record OutboxMessage(
        UUID id,
        TenantId tenantId,
        String aggregateType,
        UUID aggregateId,
        String eventType,
        int eventVersion,
        Map<String, Object> payload,
        Instant occurredAt,
        int attemptCount) {
    public OutboxMessage {
        if (id == null || tenantId == null || aggregateId == null || occurredAt == null)
            throw new IllegalArgumentException("Outbox message identity and timestamp are required");
        if (aggregateType == null || aggregateType.isBlank() || eventType == null || eventType.isBlank())
            throw new IllegalArgumentException("Outbox aggregate and event types are required");
        if (eventVersion < 1 || attemptCount < 0)
            throw new IllegalArgumentException("Invalid event version or attempt count");
        payload = Map.copyOf(payload);
    }
}
