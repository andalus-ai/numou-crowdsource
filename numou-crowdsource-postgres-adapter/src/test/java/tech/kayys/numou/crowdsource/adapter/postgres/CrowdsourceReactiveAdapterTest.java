package tech.kayys.numou.crowdsource.adapter.postgres;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.tuples.Tuple2;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.crowdsource.application.port.OutboxMessage;
import tech.kayys.numou.crowdsource.domain.AssignmentStatus;
import tech.kayys.numou.crowdsource.domain.CampaignStatus;
import tech.kayys.numou.crowdsource.domain.CrowdTaskAssignment;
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
    AssignmentRepositoryAdapter assignments;

    @Inject
    RewardEligibilityOutboxAdapter outbox;

    @Inject
    OutboxPanacheRepository outboxRepository;

    @Inject
    OutboxDispatchRepositoryAdapter outboxDispatch;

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
        assertTrue(event.payload.containsKey("submissionId"));
        assertEquals(submissionId.toString(), event.payload.get("submissionId"));
        assertEquals(taskId.toString(), event.payload.get("taskId"));
    }


    @Test
    void outboxLeasePreventsDoubleClaimAndExpiredLeaseCanBeRecovered() {
        UUID tenant = UUID.randomUUID();
        UUID otherTenant = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID otherSubmissionId = UUID.randomUUID();
        Panache.withTransaction(() -> outbox.appendApprovedSubmission(
                TenantId.of(tenant), submissionId, taskId, "party-lease", "policy-lease", NOW)
                .chain(() -> outbox.appendApprovedSubmission(TenantId.of(otherTenant),
                        otherSubmissionId, UUID.randomUUID(), "party-other", "policy-other", NOW)))
                .await().indefinitely();

        List<OutboxMessage> firstClaim = Panache.withTransaction(() ->
                outboxDispatch.claimDue(TenantId.of(tenant), "worker-a", NOW, NOW.plusSeconds(60), 10))
                .await().indefinitely();
        List<OutboxMessage> competingClaim = Panache.withTransaction(() ->
                outboxDispatch.claimDue(TenantId.of(tenant), "worker-b", NOW.plusSeconds(30), NOW.plusSeconds(90), 10))
                .await().indefinitely();
        assertEquals(1, firstClaim.size());
        assertEquals(tenant, firstClaim.get(0).tenantId().value());
        assertTrue(competingClaim.isEmpty());

        List<OutboxMessage> recoveredClaim = Panache.withTransaction(() ->
                outboxDispatch.claimDue(TenantId.of(tenant), "worker-b", NOW.plusSeconds(61), NOW.plusSeconds(121), 10))
                .await().indefinitely();
        assertEquals(1, recoveredClaim.size());
        assertEquals(firstClaim.get(0).id(), recoveredClaim.get(0).id());

        Panache.withTransaction(() -> outboxDispatch.markPublished(
                TenantId.of(tenant), recoveredClaim.get(0).id(), "worker-b", NOW.plusSeconds(62)))
                .await().indefinitely();
        OutboxEventEntity delivered = Panache.withSession(() -> outboxRepository
                .find("tenantId = ?1 and aggregateId = ?2", tenant, submissionId).firstResult())
                .await().indefinitely();
        assertTrue(delivered.publishedAt != null);
        assertTrue(delivered.claimedBy == null);
        assertTrue(delivered.claimedUntil == null);

        List<OutboxMessage> otherTenantClaim = Panache.withTransaction(() ->
                outboxDispatch.claimDue(TenantId.of(otherTenant), "worker-c",
                        NOW.plusSeconds(62), NOW.plusSeconds(122), 10))
                .await().indefinitely();
        assertEquals(1, otherTenantClaim.size());
        assertEquals(otherTenant, otherTenantClaim.get(0).tenantId().value());

        boolean crossTenantAckRejected = Panache.withTransaction(() -> outboxDispatch.markPublished(
                        TenantId.of(tenant), otherTenantClaim.get(0).id(), "worker-c", NOW.plusSeconds(63)))
                .replaceWith(false)
                .onFailure().recoverWithItem(true)
                .await().indefinitely();
        assertTrue(crossTenantAckRejected, "a tenant must not acknowledge another tenant's event");
    }

    @Test
    void submissionReviewSaveUpdatesManagedEntity() {
        UUID tenant = UUID.randomUUID();
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        persistTask(tenant, campaignId, taskId);
        CrowdSubmission submitted = new CrowdSubmission(
                submissionId, TenantId.of(tenant), taskId, "party-review-save",
                List.of("document-review-save"), "review persistence",
                NOW, NOW, SubmissionStatus.SUBMITTED, null, null);
        Panache.withTransaction(() -> submissions.save(submitted)).await().indefinitely();

        CrowdSubmission approved = submitted.review(SubmissionStatus.APPROVED,
                "verified", "reviewer-save", NOW.plusSeconds(10));
        Panache.withTransaction(() -> submissions.save(approved)).await().indefinitely();

        CrowdSubmission reloaded = Panache.withSession(() -> submissions
                .findByTenantAndId(TenantId.of(tenant), submissionId))
                .await().indefinitely().orElseThrow();
        assertEquals(SubmissionStatus.APPROVED, reloaded.status());
        assertEquals("reviewer-save", reloaded.reviewerPartyId());
        assertEquals("verified", reloaded.reviewNote());
    }

    @Test
    void concurrentClaimsCannotExceedTaskCapacity() {
        UUID tenant = UUID.randomUUID();
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        persistTask(tenant, campaignId, taskId, 1);

        CrowdTaskAssignment first = proposedClaim(tenant, taskId, "party-a", "claim-a");
        CrowdTaskAssignment second = proposedClaim(tenant, taskId, "party-b", "claim-b");

        Uni<String> firstAttempt = claim(first).onItem().transform(ignored -> "claimed")
                .onFailure().recoverWithItem(failure -> "rejected");
        Uni<String> secondAttempt = claim(second).onItem().transform(ignored -> "claimed")
                .onFailure().recoverWithItem(failure -> "rejected");

        Tuple2<String, String> outcomes = Uni.combine().all().unis(firstAttempt, secondAttempt)
                .asTuple().await().indefinitely();

        assertEquals(1, List.of(outcomes.getItem1(), outcomes.getItem2()).stream()
                .filter("claimed"::equals).count());
        long persisted = Panache.withSession(() -> assignments.count(
                "key.tenantId = ?1 and taskId = ?2 and status in (?3, ?4)",
                tenant, taskId, AssignmentStatus.CLAIMED, AssignmentStatus.SUBMITTED))
                .await().indefinitely();
        assertEquals(1L, persisted);
    }

    @Test
    void concurrentRetryWithSameIdempotencyKeyReturnsOriginalAssignment() {
        UUID tenant = UUID.randomUUID();
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        persistTask(tenant, campaignId, taskId, 1);

        CrowdTaskAssignment first = proposedClaim(tenant, taskId, "party-a", "same-key");
        CrowdTaskAssignment retry = proposedClaim(tenant, taskId, "party-a", "same-key");

        Tuple2<CrowdTaskAssignment, CrowdTaskAssignment> results = Uni.combine().all()
                .unis(claim(first), claim(retry)).asTuple().await().indefinitely();

        assertEquals(first.id(), results.getItem1().id());
        assertEquals(first.id(), results.getItem2().id());
        long persisted = Panache.withSession(() -> assignments.count(
                "key.tenantId = ?1 and taskId = ?2 and status in (?3, ?4)",
                tenant, taskId, AssignmentStatus.CLAIMED, AssignmentStatus.SUBMITTED))
                .await().indefinitely();
        assertEquals(1L, persisted);
    }


    @Test
    void concurrentReviewDecisionsSerializeOnTenantScopedSubmissionLock() {
        UUID tenant = UUID.randomUUID();
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        persistTask(tenant, campaignId, taskId);

        CrowdSubmission submitted = new CrowdSubmission(
                submissionId, TenantId.of(tenant), taskId, "party-review-lock",
                List.of("document-review-lock"), "review me", NOW, NOW,
                SubmissionStatus.SUBMITTED, null, null);
        Panache.withTransaction(() -> submissions.save(submitted)).await().indefinitely();

        Uni<String> approve = reviewWithLock(tenant, submissionId, SubmissionStatus.APPROVED, "reviewer-a");
        Uni<String> reject = reviewWithLock(tenant, submissionId, SubmissionStatus.REJECTED, "reviewer-b");
        Tuple2<String, String> results = Uni.combine().all().unis(approve, reject)
                .asTuple().await().indefinitely();

        assertEquals(1L, List.of(results.getItem1(), results.getItem2()).stream()
                .filter("reviewed"::equals).count());
        CrowdSubmission finalState = Panache.withSession(() -> submissions
                .findByTenantAndId(TenantId.of(tenant), submissionId))
                .await().indefinitely().orElseThrow();
        assertTrue(finalState.status() == SubmissionStatus.APPROVED
                || finalState.status() == SubmissionStatus.REJECTED);
    }

    private Uni<String> reviewWithLock(UUID tenant, UUID submissionId,
            SubmissionStatus decision, String reviewerPartyId) {
        return Panache.withTransaction(() -> submissions
                .findForReviewByTenantAndId(TenantId.of(tenant), submissionId)
                .onItem().transformToUni(optional -> {
                    CrowdSubmission current = optional.orElseThrow();
                    CrowdSubmission reviewed = current.review(decision, "concurrent review",
                            reviewerPartyId, NOW.plusSeconds(10));
                    return submissions.save(reviewed);
                }))
                .replaceWith("reviewed")
                .onFailure().recoverWithItem("conflict");
    }

    @Test
    void approvalWritesRollbackWhenRewardOutboxAppendFails() {
        UUID tenant = UUID.randomUUID();
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        persistTask(tenant, campaignId, taskId, 1);

        CrowdTaskAssignment submittedAssignment = new CrowdTaskAssignment(
                assignmentId, TenantId.of(tenant), taskId, "party-rollback", "claim-rollback",
                NOW, NOW.plusSeconds(1800), AssignmentStatus.SUBMITTED, NOW);
        CrowdSubmission submitted = new CrowdSubmission(
                submissionId, TenantId.of(tenant), taskId, "party-rollback",
                List.of("document-rollback"), "evidence", NOW, NOW,
                SubmissionStatus.SUBMITTED, null, null);

        Panache.withTransaction(() -> assignments.save(submittedAssignment)
                .chain(() -> submissions.save(submitted))).await().indefinitely();

        OutboxEventEntity conflictingEvent = new OutboxEventEntity();
        conflictingEvent.id = UUID.randomUUID();
        conflictingEvent.tenantId = tenant;
        conflictingEvent.aggregateType = "CROWD_SUBMISSION";
        conflictingEvent.aggregateId = UUID.randomUUID();
        conflictingEvent.eventType = "crowdsource.reward-eligibility.approved";
        conflictingEvent.eventVersion = 1;
        conflictingEvent.idempotencyKey = "crowdsource:reward-eligibility:submission:" + submissionId;
        conflictingEvent.payload = Map.of("submissionId", "different-submission");
        conflictingEvent.occurredAt = NOW;
        conflictingEvent.availableAt = NOW;
        conflictingEvent.attemptCount = 0;
        Panache.withTransaction(() -> outboxRepository.persist(conflictingEvent))
                .await().indefinitely();

        CrowdSubmission approved = submitted.review(SubmissionStatus.APPROVED,
                "approved", "reviewer-rollback", NOW.plusSeconds(10));

        boolean rolledBack = Panache.withTransaction(() -> assignments.findActiveByTenantTaskAndParticipant(
                        TenantId.of(tenant), taskId, "party-rollback")
                .onItem().transformToUni(optional -> assignments.save(
                        optional.orElseThrow().complete(NOW.plusSeconds(10))))
                .onItem().transformToUni(ignored -> submissions.save(approved))
                .onItem().transformToUni(ignored -> outbox.appendApprovedSubmission(
                        TenantId.of(tenant), submissionId, taskId, "party-rollback",
                        "reward-policy-v1", NOW.plusSeconds(10))))
                .replaceWith(false)
                .onFailure().recoverWithItem(true)
                .await().indefinitely();
        assertTrue(rolledBack, "conflicting outbox append must fail and roll back the transaction");

        CrowdTaskAssignment afterRollback = Panache.withSession(() -> assignments
                .findByTenantAndId(TenantId.of(tenant), assignmentId))
                .await().indefinitely().orElseThrow();
        Optional<CrowdSubmission> submissionAfterRollback = Panache.withSession(() ->
                submissions.findByTenantAndId(TenantId.of(tenant), submissionId))
                .await().indefinitely();

        assertEquals(AssignmentStatus.SUBMITTED, afterRollback.status());
        assertEquals(SubmissionStatus.SUBMITTED, submissionAfterRollback.orElseThrow().status());
    }

    private Uni<CrowdTaskAssignment> claim(CrowdTaskAssignment assignment) {
        return Panache.withTransaction(() -> assignments.claimAtomically(assignment, 1));
    }

    private static CrowdTaskAssignment proposedClaim(UUID tenant, UUID taskId,
            String participant, String idempotencyKey) {
        return new CrowdTaskAssignment(UUID.randomUUID(), TenantId.of(tenant), taskId,
                participant, idempotencyKey, NOW, NOW.plusSeconds(1800),
                AssignmentStatus.CLAIMED, NOW);
    }

    private static void persistTask(UUID tenantId, UUID campaignId, UUID taskId) {
        persistTask(tenantId, campaignId, taskId, 2);
    }

    private static void persistTask(UUID tenantId, UUID campaignId, UUID taskId, int capacity) {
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
        task.capacity = capacity;
        task.rewardPolicyId = "reward-policy-v1";
        task.opensAt = NOW.minusSeconds(60);
        task.closesAt = NOW.plusSeconds(1800);
        task.status = TaskStatus.OPEN;

        Uni<Void> persist = Panache.getSession().onItem().transformToUni(session ->
                session.persist(campaign).chain(() -> session.persist(task)));
        Panache.withTransaction(() -> persist).await().indefinitely();
    }
}
