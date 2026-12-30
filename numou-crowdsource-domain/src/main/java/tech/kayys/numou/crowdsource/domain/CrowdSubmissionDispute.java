package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Independent appeal record; it never changes the submission's review decision directly. */
public record CrowdSubmissionDispute(UUID id, TenantId tenantId, UUID submissionId,
        int submissionRevision, String appellantPartyId, String originalReviewerPartyId,
        String reason, List<String> evidenceDocumentIds, Instant openedAt, Instant resolutionDeadline,
        DisputeStatus status, String adjudicatorPartyId, DisputeOutcome outcome,
        String resolutionNote, Instant resolvedAt) {
    public CrowdSubmissionDispute {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(submissionId, "submissionId");
        if (submissionRevision < 1) throw new IllegalArgumentException("submissionRevision must be positive");
        appellantPartyId = required(appellantPartyId, "appellantPartyId");
        originalReviewerPartyId = required(originalReviewerPartyId, "originalReviewerPartyId");
        reason = required(reason, "reason");
        evidenceDocumentIds = List.copyOf(Objects.requireNonNull(evidenceDocumentIds, "evidenceDocumentIds"));
        evidenceDocumentIds.forEach(id -> required(id, "evidenceDocumentId"));
        Objects.requireNonNull(openedAt, "openedAt");
        Objects.requireNonNull(resolutionDeadline, "resolutionDeadline");
        if (!resolutionDeadline.isAfter(openedAt))
            throw new IllegalArgumentException("resolutionDeadline must be after openedAt");
        Objects.requireNonNull(status, "status");
        if (status == DisputeStatus.RESOLVED) {
            adjudicatorPartyId = required(adjudicatorPartyId, "adjudicatorPartyId");
            if (adjudicatorPartyId.equals(originalReviewerPartyId) || adjudicatorPartyId.equals(appellantPartyId))
                throw new IllegalArgumentException("Adjudicator must be independent of the appellant and original reviewer");
            Objects.requireNonNull(outcome, "outcome");
            resolutionNote = required(resolutionNote, "resolutionNote");
            Objects.requireNonNull(resolvedAt, "resolvedAt");
            if (resolvedAt.isBefore(openedAt)) throw new IllegalArgumentException("resolvedAt precedes openedAt");
        } else if (outcome != null || resolvedAt != null) {
            throw new IllegalArgumentException("Unresolved dispute cannot have a resolution");
        }
    }

    public static CrowdSubmissionDispute open(UUID id, TenantId tenantId, UUID submissionId,
            int revision, String appellant, String reviewer, String reason, List<String> evidence,
            Instant now, Instant deadline) {
        return new CrowdSubmissionDispute(id, tenantId, submissionId, revision, appellant, reviewer,
                reason, evidence, now, deadline, DisputeStatus.OPEN, null, null, null, null);
    }

    public CrowdSubmissionDispute withdraw(String participantPartyId) {
        if (status != DisputeStatus.OPEN)
            throw new IllegalStateException("Only an unassigned open dispute can be withdrawn");
        if (!appellantPartyId.equals(required(participantPartyId, "participantPartyId")))
            throw new SecurityException("Only the appellant may withdraw this dispute");
        return new CrowdSubmissionDispute(id, tenantId, submissionId, submissionRevision,
                appellantPartyId, originalReviewerPartyId, reason, evidenceDocumentIds,
                openedAt, resolutionDeadline, DisputeStatus.WITHDRAWN, null, null, null, null);
    }

    public CrowdSubmissionDispute resolve(String adjudicator, DisputeOutcome decision, String note, Instant now) {
        if (status != DisputeStatus.OPEN && status != DisputeStatus.UNDER_REVIEW)
            throw new IllegalStateException("Dispute is not open for resolution");
        Objects.requireNonNull(now, "now");
        return new CrowdSubmissionDispute(id, tenantId, submissionId, submissionRevision,
                appellantPartyId, originalReviewerPartyId, reason, evidenceDocumentIds,
                openedAt, resolutionDeadline, DisputeStatus.RESOLVED, adjudicator, decision, note, now);
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}
