package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Immutable audit record for one review decision on one submission revision. */
public record CrowdSubmissionReview(UUID id, TenantId tenantId, UUID submissionId,
        int revisionNumber, SubmissionStatus decision, String feedback,
        String reviewerPartyId, Instant reviewedAt) {
    public CrowdSubmissionReview {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(submissionId, "submissionId");
        if (revisionNumber < 1) throw new IllegalArgumentException("revisionNumber must be positive");
        if (decision != SubmissionStatus.APPROVED && decision != SubmissionStatus.REJECTED
                && decision != SubmissionStatus.REVISION_REQUESTED)
            throw new IllegalArgumentException("Review history requires a final review decision");
        feedback = feedback == null ? "" : feedback.trim();
        if (decision == SubmissionStatus.REVISION_REQUESTED && feedback.isBlank())
            throw new IllegalArgumentException("Revision request requires feedback");
        if (reviewerPartyId == null || reviewerPartyId.isBlank())
            throw new IllegalArgumentException("reviewerPartyId is required");
        reviewerPartyId = reviewerPartyId.trim();
        Objects.requireNonNull(reviewedAt, "reviewedAt");
    }
}
