package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;

/** Host-provided transport adapter; delivery must be idempotent by OutboxMessage.id. */
public interface OutboxEventPublisher {
    Uni<Void> publish(OutboxMessage message);
}
