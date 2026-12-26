package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import java.util.UUID;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/**
 * Host-owned authorization boundary for operational outbox actions.
 * The returned reference is an opaque authenticated operator reference, not a Party ID.
 */
public interface OutboxOperationsAuthorization {
    Uni<Void> requireInspectPermission(TenantId tenantId);

    Uni<String> requireReplayPermission(TenantId tenantId, UUID eventId);
}
