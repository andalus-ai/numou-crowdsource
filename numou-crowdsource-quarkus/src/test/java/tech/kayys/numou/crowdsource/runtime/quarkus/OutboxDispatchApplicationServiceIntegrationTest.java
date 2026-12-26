package tech.kayys.numou.crowdsource.runtime.quarkus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxEventEntity;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxPanacheRepository;
import tech.kayys.numou.crowdsource.adapter.postgres.RewardEligibilityOutboxAdapter;
import tech.kayys.numou.crowdsource.application.OutboxDispatchService;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@QuarkusTest
@QuarkusTestResource(CrowdsourcePostgresTestResource.class)
class OutboxDispatchApplicationServiceIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(TestCrowdsourceContext.TENANT);

    @Inject
    OutboxDispatchService dispatcher;

    @Inject
    RewardEligibilityOutboxAdapter outbox;

    @Inject
    OutboxPanacheRepository repository;

    @Test
    void dispatcherClaimsCurrentTrustedTenantAndAcknowledgesWithCoreUnitOfWork() {
        UUID submissionId = UUID.randomUUID();
        Panache.withTransaction(() -> outbox.appendApprovedSubmission(TENANT, submissionId,
                UUID.randomUUID(), "party-test-participant", "policy-test", NOW))
                .await().indefinitely();

        int published = dispatcher.dispatchBatch("test-worker-" + UUID.randomUUID(),
                10, NOW, Duration.ofMinutes(1)).await().indefinitely();

        OutboxEventEntity event = Panache.withSession(() -> repository
                .find("tenantId = ?1 and aggregateId = ?2", TENANT.value(), submissionId)
                .firstResult()).await().indefinitely();
        assertEquals(1, published);
        assertNotNull(event);
        assertNotNull(event.publishedAt);
        assertEquals(0, event.attemptCount);
    }
}
