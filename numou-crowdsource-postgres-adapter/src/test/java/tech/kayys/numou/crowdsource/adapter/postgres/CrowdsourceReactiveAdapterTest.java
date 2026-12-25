package tech.kayys.numou.crowdsource.adapter.postgres;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.crowdsource.domain.CampaignStatus;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.SubmissionStatus;
import tech.kayys.numou.crowdsource.domain.TaskStatus;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@QuarkusTest
@QuarkusTestResource(CrowdsourcePostgresTestResource.class)
class CrowdsourceReactiveAdapterTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Inject
    SubmissionRepositoryAdapter submissions;

    @Inject
    RewardEligibilityOutboxAdapter outbox;

    @Inject
    OutboxPanacheRepository outboxRepository;

    @Test
    void submissionAdapterRoundTripsJsonbAndEnforcesTenantScopedLookup() {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();

        persistTask(tenantA, campaignId, taskId);

        CrowdSubmission submission = new CrowdSubmission(
                submissionId, TenantId.of(tenantA), taskId, "party-123",
                List.of("document-a", "document-b"), "field observation",
                NOW, NOW, SubmissionStatus.SUBMITTED, null, null);

        Panache.withTransaction(() -> submissions.save(submission)).await().indefinitely();

        Optional<CrowdSubmission> found = Panache.withSession(
                () -> submissions.findByTenantAndId(TenantId.of(tenantA), submissionId))
                .await().indefinitely();
        Optional<CrowdSubmission> hiddenFromOtherTenant = Panache.withSession(
                () -> submissions.findByTenantAndId(TenantId.of(tenantB), submissionId))
                .await().indefinitely();

        assertTrue(found.isPresent());
        assertEquals(List.of("document-a", "document-b"), found.orElseThrow().evidenceDocumentIds());
        assertTrue(hiddenFromOtherTenant.isEmpty());
    }

    @Test
    void rewardEligibilityOutboxPersistsJsonbPayloadAndIsIdempotent() {
        UUID tenant = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();

        Panache.withTransaction(() -> outbox.appendApprovedSubmission(
                TenantId.of(tenant), submissionId, taskId, "party-456", "reward-policy-v1", NOW))
                .await().indefinitely();
        Panache.withTransaction(() -> outbox.appendApprovedSubmission(
                TenantId.of(tenant), submissionId, taskId, "party-456", "reward-policy-v1", NOW))
                .await().indefinitely();

        OutboxEventEntity event = Panache.withSession(() -> outboxRepository
                .find("tenantId = ?1 and aggregateId = ?2", tenant, submissionId).firstResult())
                .await().indefinitely();

        assertTrue(event != null);
        assertEquals("crowdsource.reward-eligibility.approved", event.eventType);
        assertEquals("submissionId", event.payload.containsKey("submissionId") ? "submissionId" : "");
        assertEquals(submissionId.toString(), event.payload.get("submissionId"));
        assertEquals(taskId.toString(), event.payload.get("taskId"));
    }

    private static void persistTask(UUID tenantId, UUID campaignId, UUID taskId) {
        CampaignEntity campaign = new CampaignEntity();
        campaign.key = new TenantScopedId(tenantId, campaignId);
        campaign.ownerPartyId = "owner-party";
        campaign.title = "Integration campaign";
        campaign.description = "";
        campaign.startsAt = NOW.minusSeconds(60);
        campaign.endsAt = NOW.plusSeconds(3600);
        campaign.createdAt = NOW;
        campaign.updatedAt = NOW;
        campaign.status = CampaignStatus.PUBLISHED;

        TaskEntity task = new TaskEntity();
        task.key = new TenantScopedId(tenantId, taskId);
        task.campaignId = campaignId;
        task.title = "Integration task";
        task.description = "";
        task.capacity = 2;
        task.rewardPolicyId = "reward-policy-v1";
        task.opensAt = NOW.minusSeconds(60);
        task.closesAt = NOW.plusSeconds(1800);
        task.status = TaskStatus.OPEN;

        Uni<Void> persist = Panache.getSession().onItem().transformToUni(session ->
                session.persist(campaign).chain(() -> session.persist(task)));
        Panache.withTransaction(() -> persist).await().indefinitely();
    }
}
