package tech.kayys.numou.crowdsource.runtime.quarkus;

import static org.junit.jupiter.api.Assertions.*;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.crowdsource.adapter.postgres.DisputeRepositoryAdapter;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxPanacheRepository;
import tech.kayys.numou.crowdsource.application.DisputeApplicationService;
import tech.kayys.numou.crowdsource.domain.DisputeOutcome;
import tech.kayys.numou.crowdsource.domain.DisputeStatus;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.SubmissionStatus;
import tech.kayys.numou.crowdsource.application.port.SubmissionRepository;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@QuarkusTest
@QuarkusTestResource(CrowdsourcePostgresTestResource.class)
class DisputeApplicationServiceIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(TestCrowdsourceContext.TENANT);

    @Inject DisputeApplicationService disputes;
    @Inject SubmissionRepository submissions;
    @Inject DisputeRepositoryAdapter disputeRepository;
    @Inject OutboxPanacheRepository outbox;

    @Test
    void participantCanAppealRejectedRevisionAndIndependentAdjudicatorResolutionIsAudited() {
        UUID submissionId = UUID.randomUUID();
        CrowdSubmission rejected = new CrowdSubmission(submissionId, TENANT, UUID.randomUUID(),
                "party-test-participant", List.of("document-original"), "original response",
                NOW, NOW, SubmissionStatus.REJECTED, "Insufficient evidence",
                "party-test-reviewer", 2);
        Panache.withTransaction(() -> submissions.save(rejected)).await().indefinitely();

        var opened = disputes.open(submissionId, "The reviewer overlooked the signed report",
                List.of("document-appeal"), NOW.plusSeconds(30)).await().indefinitely();
        assertEquals(DisputeStatus.OPEN, opened.status());
        assertEquals(2, opened.submissionRevision());
        assertEquals(List.of("document-appeal"), opened.evidenceDocumentIds());

        var resolved = disputes.resolve(opened.id(), DisputeOutcome.OVERTURNED,
                "Independent review confirms the evidence", NOW.plusSeconds(90)).await().indefinitely();
        assertEquals(DisputeStatus.RESOLVED, resolved.status());
        assertEquals("party-independent-adjudicator", resolved.adjudicatorPartyId());

        var stored = Panache.withSession(() -> disputeRepository.lockDispute(TENANT, opened.id()))
                .await().indefinitely().orElseThrow();
        assertEquals(DisputeOutcome.OVERTURNED, stored.outcome());

        var event = Panache.withSession(() -> outbox.find(
                "tenantId = ?1 and aggregateId = ?2", TENANT.value(), opened.id()).firstResult())
                .await().indefinitely().orElseThrow();
        assertEquals("crowdsource.submission-dispute.resolved", event.eventType);
        assertEquals("OVERTURNED", event.payload.get("outcome"));

        // Dispute resolution is recorded separately; it does not silently mutate review state or settle rewards.
        var unchanged = Panache.withSession(() -> submissions.findByTenantAndId(TENANT, submissionId))
                .await().indefinitely().orElseThrow();
        assertEquals(SubmissionStatus.REJECTED, unchanged.status());
    }

    @Test
    void duplicateActiveAppealIsRejected() {
        UUID submissionId = UUID.randomUUID();
        CrowdSubmission rejected = new CrowdSubmission(submissionId, TENANT, UUID.randomUUID(),
                "party-test-participant", List.of("document-original"), "original response",
                NOW, NOW, SubmissionStatus.REJECTED, "Rejected", "party-test-reviewer", 1);
        Panache.withTransaction(() -> submissions.save(rejected)).await().indefinitely();
        disputes.open(submissionId, "Appeal one", List.of(), NOW.plusSeconds(10)).await().indefinitely();
        assertThrows(RuntimeException.class, () -> disputes.open(submissionId, "Appeal two",
                List.of(), NOW.plusSeconds(20)).await().indefinitely());
    }

    @Test
    void appealAfterPolicyDeadlineIsRejected() {
        UUID submissionId = UUID.randomUUID();
        CrowdSubmission rejected = new CrowdSubmission(submissionId, TENANT, UUID.randomUUID(),
                "party-test-participant", List.of("document-original"), "original response",
                NOW, NOW, SubmissionStatus.REJECTED, "Rejected", "party-test-reviewer", 1);
        Panache.withTransaction(() -> submissions.save(rejected)).await().indefinitely();
        assertThrows(RuntimeException.class, () -> disputes.open(submissionId, "Late appeal",
                List.of(), NOW.plusSeconds(7 * 24 * 3600L + 1)).await().indefinitely());
    }
}
