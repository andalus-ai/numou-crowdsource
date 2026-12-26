package tech.kayys.numou.crowdsource.runtime.quarkus;

import io.smallrye.mutiny.Uni;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import tech.kayys.numou.crowdsource.application.port.OutboxEventPublisher;
import tech.kayys.numou.crowdsource.application.port.OutboxMessage;

/** Explicit no-op publisher for composition tests; never packaged in the production artifact. */
@Alternative
@Priority(1)
@ApplicationScoped
public class TestOutboxEventPublisher implements OutboxEventPublisher {
    @Override
    public Uni<Void> publish(OutboxMessage message) {
        return Uni.createFrom().voidItem();
    }
}
