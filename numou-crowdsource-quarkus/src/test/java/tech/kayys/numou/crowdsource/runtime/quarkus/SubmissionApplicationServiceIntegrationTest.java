package tech.kayys.numou.crowdsource.runtime.quarkus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.tuples.Tuple2;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.crowdsource.adapter.postgres.AssignmentRepositoryAdapter;
import tech.kayys.numou.crowdsource.adapter.postgres.CampaignEntity;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxEventEntity;
import tech.kayys.numou.crowdsource.adapter.postgres.OutboxPanacheRepository;
import tech.kayys.numou.crowdsource.adapter.postgres.SubmissionRepositoryAdapter;
import tech.kayys.numou.crowdsource.adapter.postgres.SubmissionReviewEntity;
import tech.kayys.numou.crowdsource.adapter.postgres.TaskEntity;
import tech.kayys.numou.crowdsource.adapter.postgres.TenantScopedId;
import tech.kayys.numou.crowdsource.application.SubmissionApplicationService;
import tech.kayys.numou.crowdsource.domain.AssignmentStatus;
import tech.kayys.numou.crowdsource.domain.CampaignStatus;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionRevision;
import tech.kayys.numou.crowdsource.domain.CrowdTaskAssignment;
import tech.kayys.numou.crowdsource.domain.SubmissionStatus;
import tech.kayys.numou.crowdsource.domain.TaskStatus;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

@QuarkusTest
@QuarkusTestResource(CrowdsourcePostgresTestResource.class)
class SubmissionApplicationServiceIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(TestCrowdsourceContext.TENANT);

    @Inject
    SubmissionApplicationService submissions;

    @Inject
    AssignmentRepositoryAdapter assignments;

    @Inject
    SubmissionRepositoryAdapter submissionRepository;

    @Inject
    OutboxPanacheRepository outboxRepository;

    @Test
    void approvalUsesProductionFoundationUnitOfWorkAndCommitsAssignmentSubmissionAndOutbox() {
        Fixture fixture = seedSubmittedWork();

        CrowdSubmission approved = submissions.review(fixture.submissionId(),
                SubmissionStatus.APPROVED, "evidence accepted", NOW.plusSeconds(30))
                .await().indefinitely();

        CrowdTaskAssignment completed = Panache.withSession(() -> assignments
                .findByTenantAndId(TENANT, fixture.assignmentId()))
                .await().indefinitely().orElseThrow();
        OutboxEventEntity event = Panache.withSession(() -> outboxRepository
                .find("tenantId = ?1 and aggregateId = ?2", TENANT.value(), fixture.submissionId())
                .firstResult()).await().indefinitely();

        assertEquals(SubmissionStatus.APPROVED, approved.status());
        assertEquals(AssignmentStatus.COMPLETED, completed.status());
        assertTrue(event != null);
        assertEquals("crowdsource.reward-eligibility.approved", event.eventType);
        assertEquals(fixture.submissionId().toString(), event.payload.get("submissionId"));
    }

    @Test
    void outboxConflictRollsBackApplicationServiceApproval() {
        Fixture fixture = seedSubmittedWork();
        OutboxEventEntity conflict = new OutboxEventEntity();
        conflict.id = UUID.randomUUID();
        conflict.tenantId = TENANT.value();
        conflict.aggregateType = "CROWD_SUBMISSION";
        conflict.aggregateId = UUID.randomUUID();
        conflict.eventType = "crowdsource.reward-eligibility.approved";
        conflict.eventVersion = 1;
        conflict.idempotencyKey = "crowdsource:reward-eligibility:submission:" + fixture.submissionId();
        conflict.payload = Map.of("submissionId", "different-submission");
        conflict.occurredAt = NOW;
        conflict.availableAt = NOW;
        conflict.attemptCount = 0;
        Panache.withTransaction(() -> outboxRepository.persist(conflict).replaceWithVoid())
                .await().indefinitely();

        assertThrows(RuntimeException.class, () -> submissions.review(fixture.submissionId(),
                SubmissionStatus.APPROVED, "evidence accepted", NOW.plusSeconds(30))
                .await().indefinitely());

        CrowdTaskAssignment unchangedAssignment = Panache.withSession(() -> assignments
                .findByTenantAndId(TENANT, fixture.assignmentId()))
                .await().indefinitely().orElseThrow();
        CrowdSubmission unchangedSubmission = Panache.withSession(() -> submissionRepository
                .findByTenantAndId(TENANT, fixture.submissionId()))
                .await().indefinitely().orElseThrow();

        assertEquals(AssignmentStatus.SUBMITTED, unchangedAssignment.status());
        assertEquals(SubmissionStatus.SUBMITTED, unchangedSubmission.status());
    }


    @Test
    void revisionRequestIsRecordedAndParticipantCanResubmitSameSubmissionBeforeDeadline() {
        Fixture fixture = seedSubmittedWork();

        CrowdSubmission revisionRequested = submissions.review(fixture.submissionId(),
                SubmissionStatus.REVISION_REQUESTED, "Attach a signed field report", NOW.plusSeconds(30))
                .await().indefinitely();
        assertEquals(SubmissionStatus.REVISION_REQUESTED, revisionRequested.status());

        CrowdSubmission revised = submissions.resubmit(fixture.submissionId(),
                List.of("document-revised-evidence"), "Updated field report", NOW.plusSeconds(60))
                .await().indefinitely();

        assertEquals(fixture.submissionId(), revised.id());
        assertEquals(2, revised.revisionNumber());
        assertEquals(SubmissionStatus.SUBMITTED, revised.status());
        assertEquals(List.of("document-revised-evidence"), revised.evidenceDocumentIds());
        assertNull(revised.reviewerPartyId());
        assertNull(revised.reviewNote());

        List<SubmissionReviewEntity> history = Panache.withSession(() ->
                Panache.getSession().onItem().transformToUni(session ->
                        session.createQuery("from SubmissionReviewEntity where tenantId = ?1 and submissionId = ?2",
                                SubmissionReviewEntity.class)
                                .setParameter(1, TENANT.value())
                                .setParameter(2, fixture.submissionId())
                                .getResultList())).await().indefinitely();
        assertEquals(1, history.size());
        assertEquals(1, history.get(0).revisionNumber);
        assertEquals(SubmissionStatus.REVISION_REQUESTED, history.get(0).decision);
        assertEquals("Attach a signed field report", history.get(0).feedback);

        List<CrowdSubmissionRevision> revisions = Panache.withSession(() ->
                submissionRepository.findRevisionHistory(TENANT, fixture.submissionId()))
                .await().indefinitely();
        assertEquals(2, revisions.size());
        assertEquals(1, revisions.get(0).revisionNumber());
        assertEquals(List.of("document-test-evidence"), revisions.get(0).evidenceDocumentIds());
        assertEquals("field evidence", revisions.get(0).responseText());
        assertEquals(2, revisions.get(1).revisionNumber());
        assertEquals(List.of("document-revised-evidence"), revisions.get(1).evidenceDocumentIds());
        assertEquals("Updated field report", revisions.get(1).responseText());
    }

    @Test
    void concurrentResubmissionsCreateExactlyOneNextRevision() {
        Fixture fixture = seedSubmittedWork();
        submissions.review(fixture.submissionId(), SubmissionStatus.REVISION_REQUESTED,
                "Please revise", NOW.plusSeconds(30)).await().indefinitely();

        Uni<String> first = submissions.resubmit(fixture.submissionId(),
                List.of("document-revision-a"), "revision A", NOW.plusSeconds(60))
                .onItem().transform(ignored -> "saved").onFailure().recoverWithItem("conflict");
        Uni<String> second = submissions.resubmit(fixture.submissionId(),
                List.of("document-revision-b"), "revision B", NOW.plusSeconds(60))
                .onItem().transform(ignored -> "saved").onFailure().recoverWithItem("conflict");
        Tuple2<String, String> outcomes = Uni.combine().all().unis(first, second).asTuple().await().indefinitely();
        assertEquals(1L, List.of(outcomes.getItem1(), outcomes.getItem2()).stream()
                .filter("saved"::equals).count());

        List<CrowdSubmissionRevision> revisions = Panache.withSession(() ->
                submissionRepository.findRevisionHistory(TENANT, fixture.submissionId()))
                .await().indefinitely();
        assertEquals(2, revisions.size());
        assertEquals(1, revisions.get(0).revisionNumber());
        assertEquals(2, revisions.get(1).revisionNumber());
    }

    @Test
    void resubmissionAfterTaskDeadlineIsRejected() {
        Fixture fixture = seedSubmittedWork();
        submissions.review(fixture.submissionId(), SubmissionStatus.REVISION_REQUESTED,
                "Please update evidence", NOW.plusSeconds(30)).await().indefinitely();

        assertThrows(RuntimeException.class, () -> submissions.resubmit(fixture.submissionId(),
                List.of("document-too-late"), "Late response", NOW.plusSeconds(1800))
                .await().indefinitely());
        CrowdSubmission unchanged = Panache.withSession(() -> submissionRepository
                .findByTenantAndId(TENANT, fixture.submissionId()))
                .await().indefinitely().orElseThrow();
        assertEquals(1, unchanged.revisionNumber());
        assertEquals(SubmissionStatus.REVISION_REQUESTED, unchanged.status());
    }

    @Test
    void competingApplicationServiceReviewDecisionsSerializeOnTheSubmissionRow() {
        Fixture fixture = seedSubmittedWork();

        Uni<String> approve = submissions.review(fixture.submissionId(),
                SubmissionStatus.APPROVED, "approve", NOW.plusSeconds(30))
                .onItem().transform(ignored -> "reviewed")
                .onFailure().recoverWithItem("conflict");
        Uni<String> reject = submissions.review(fixture.submissionId(),
                SubmissionStatus.REJECTED, "reject", NOW.plusSeconds(30))
                .onItem().transform(ignored -> "reviewed")
                .onFailure().recoverWithItem("conflict");

        Tuple2<String, String> outcomes = Uni.combine().all().unis(approve, reject)
                .asTuple().await().indefinitely();
        assertEquals(1L, List.of(outcomes.getItem1(), outcomes.getItem2()).stream()
                .filter("reviewed"::equals).count());

        CrowdSubmission finalState = Panache.withSession(() -> submissionRepository
                .findByTenantAndId(TENANT, fixture.submissionId()))
                .await().indefinitely().orElseThrow();
        assertTrue(finalState.status() == SubmissionStatus.APPROVED
                || finalState.status() == SubmissionStatus.REJECTED);
    }

    private Fixture seedSubmittedWork() {
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();

        CampaignEntity campaign = new CampaignEntity();
        campaign.key = new TenantScopedId(TENANT.value(), campaignId);
        campaign.ownerPartyId = "party-test-owner";
        campaign.title = "Application integration campaign";
        campaign.description = "";
        campaign.startsAt = NOW.minusSeconds(60);
        campaign.endsAt = NOW.plusSeconds(3600);
        campaign.createdAt = NOW;
        campaign.updatedAt = NOW;
        campaign.status = CampaignStatus.PUBLISHED;

        TaskEntity task = new TaskEntity();
        task.key = new TenantScopedId(TENANT.value(), taskId);
        task.campaignId = campaignId;
        task.title = "Application integration task";
        task.description = "";
        task.capacity = 1;
        task.rewardPolicyId = "reward-policy-test";
        task.opensAt = NOW.minusSeconds(60);
        task.closesAt = NOW.plusSeconds(1800);
        task.status = TaskStatus.OPEN;

        CrowdTaskAssignment assignment = new CrowdTaskAssignment(assignmentId, TENANT, taskId,
                "party-test-participant", "claim-" + assignmentId, NOW.minusSeconds(10),
                NOW.plusSeconds(1800), AssignmentStatus.SUBMITTED, NOW);
        CrowdSubmission submission = new CrowdSubmission(submissionId, TENANT, taskId,
                "party-test-participant", List.of("document-test-evidence"), "field evidence",
                NOW.minusSeconds(10), NOW, SubmissionStatus.SUBMITTED, null, null, 1);

        Panache.withTransaction(() -> Panache.getSession().onItem().transformToUni(session ->
                session.persist(campaign)
                        .chain(() -> session.persist(task))
                        .chain(() -> assignments.save(assignment))
                        .chain(() -> submissionRepository.save(submission))
                        .replaceWithVoid())).await().indefinitely();
        return new Fixture(assignmentId, submissionId);
    }

    private record Fixture(UUID assignmentId, UUID submissionId) {}
}
