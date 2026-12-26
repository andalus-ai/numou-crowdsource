package tech.kayys.numou.crowdsource.runtime.quarkus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxEventEntity;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxPanacheRepository;
import tech.kayys.numou.crowdsource.application.OutboxDeadLetterApplicationService;
import tech.kayys.numou.crowdsource.application.port.DeadLetterOutboxEntry;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@QuarkusTest
@QuarkusTestResource(CrowdsourcePostgresTestResource.class)
class OutboxDeadLetterApplicationServiceIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(TestCrowdsourceContext.TENANT);

    @Inject
    OutboxDeadLetterApplicationService deadLetters;

    @Inject
    OutboxPanacheRepository repository;

    @Test
    void inspectionIsTenantScopedAndReplayResetsDeliveryCycleWithAudit() {
        UUID ownEventId = UUID.randomUUID();
        UUID otherTenantEventId = UUID.randomUUID();
        OutboxEventEntity ownEvent = deadLetter(ownEventId, TENANT.value(), "own-event");
        OutboxEventEntity otherTenantEvent = deadLetter(otherTenantEventId, UUID.randomUUID(), "other-event");
        Panache.withTransaction(() -> repository.persist(ownEvent)
                .chain(() -> repository.persist(otherTenantEvent)).replaceWithVoid())
                .await().indefinitely();

        List<DeadLetterOutboxEntry> visible = deadLetters.list(50, null).await().indefinitely();
        assertEquals(1, visible.size());
        DeadLetterOutboxEntry entry = visible.get(0);
        assertEquals(ownEventId, entry.id());
        assertEquals(TENANT, entry.tenantId());
        assertEquals(12, entry.attemptCount());

        deadLetters.replay(ownEventId, NOW.plusSeconds(60)).await().indefinitely();
        OutboxEventEntity replayed = Panache.withSession(() -> repository
                .find("tenantId = ?1 and id = ?2", TENANT.value(), ownEventId).firstResult())
                .await().indefinitely();
        assertNotNull(replayed);
        assertNull(replayed.deadLetteredAt);
        assertEquals(0, replayed.attemptCount);
        assertEquals(1, replayed.replayCount);
        assertEquals(NOW.plusSeconds(60), replayed.availableAt);
        assertEquals(NOW.plusSeconds(60), replayed.lastReplayedAt);
        assertEquals("test-operator-reference", replayed.lastReplayedBy);

        boolean crossTenantReplayRejected = deadLetters.replay(otherTenantEventId, NOW.plusSeconds(90))
                .replaceWith(false)
                .onFailure().recoverWithItem(true)
                .await().indefinitely();
        assertTrue(crossTenantReplayRejected, "a tenant must not replay another tenant's dead letter");
        OutboxEventEntity untouched = Panache.withSession(() -> repository
                .find("tenantId = ?1 and id = ?2", otherTenantEvent.tenantId, otherTenantEventId).firstResult())
                .await().indefinitely();
        assertNotNull(untouched.deadLetteredAt);
        assertEquals(12, untouched.attemptCount);
    }

    private static OutboxEventEntity deadLetter(UUID id, UUID tenantId, String key) {
        OutboxEventEntity event = new OutboxEventEntity();
        event.id = id;
        event.tenantId = tenantId;
        event.aggregateType = "CROWD_SUBMISSION";
        event.aggregateId = UUID.randomUUID();
        event.eventType = "crowdsource.reward-eligibility.approved";
        event.eventVersion = 1;
        event.idempotencyKey = "dead-letter-test:" + key;
        event.payload = Map.of("submissionId", UUID.randomUUID().toString());
        event.occurredAt = NOW.minusSeconds(120);
        event.availableAt = NOW.minusSeconds(60);
        event.attemptCount = 12;
        event.lastError = "publisher unavailable";
        event.deadLetteredAt = NOW.minusSeconds(30);
        event.replayCount = 0;
        return event;
    }
}
