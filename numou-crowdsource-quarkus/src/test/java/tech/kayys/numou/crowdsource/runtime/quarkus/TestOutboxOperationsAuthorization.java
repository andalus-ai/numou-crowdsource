package tech.kayys.numou.crowdsource.runtime.quarkus;

import io.smallrye.mutiny.Uni;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.UUID;
import tech.kayys.numou.crowdsource.application.port.OutboxOperationsAuthorization;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

/** Explicit test authorization alternative; production hosts must provide their own policy. */
@Alternative
@Priority(1)
@ApplicationScoped
public class TestOutboxOperationsAuthorization implements OutboxOperationsAuthorization {
    @Override
    public Uni<Void> requireInspectPermission(TenantId tenantId) {
        return Uni.createFrom().voidItem();
    }

    @Override
    public Uni<String> requireReplayPermission(TenantId tenantId, UUID eventId) {
        return Uni.createFrom().item("test-operator-reference");
    }
}
