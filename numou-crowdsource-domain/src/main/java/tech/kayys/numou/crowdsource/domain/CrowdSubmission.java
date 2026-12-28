package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Evidence-backed participant response. Evidence is referenced by Document ID, never copied. */
public record CrowdSubmission(UUID id, TenantId tenantId, UUID taskId, String participantPartyId,
        List<String> evidenceDocumentIds, String responseText, Instant submittedAt,
        Instant updatedAt, SubmissionStatus status, String reviewNote, String reviewerPartyId,
        int revisionNumber) {
    public CrowdSubmission {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(taskId, "taskId");
        participantPartyId = required(participantPartyId, "participantPartyId");
        evidenceDocumentIds = List.copyOf(Objects.requireNonNull(evidenceDocumentIds, "evidenceDocumentIds"));
        responseText = responseText == null ? "" : responseText.trim();
        if (evidenceDocumentIds.isEmpty() && responseText.isBlank())
            throw new IllegalArgumentException("Submission must contain text or at least one evidence reference");
        for (String documentId : evidenceDocumentIds) required(documentId, "evidenceDocumentId");
        Objects.requireNonNull(submittedAt, "submittedAt is required");
        Objects.requireNonNull(updatedAt, "updatedAt is required");
        if (updatedAt.isBefore(submittedAt)) throw new IllegalArgumentException("updatedAt cannot precede submittedAt");
        Objects.requireNonNull(status, "status is required");
        if (revisionNumber < 1) throw new IllegalArgumentException("revisionNumber must be positive");
        if (status == SubmissionStatus.APPROVED || status == SubmissionStatus.REJECTED || status == SubmissionStatus.REVISION_REQUESTED)
            required(reviewerPartyId, "reviewerPartyId");
    }

    public CrowdSubmission review(SubmissionStatus decision, String note, String reviewerId, Instant now) {
        if (status != SubmissionStatus.SUBMITTED && status != SubmissionStatus.UNDER_REVIEW)
            throw new IllegalStateException("Submission cannot be reviewed from " + status);
        if (decision != SubmissionStatus.APPROVED && decision != SubmissionStatus.REJECTED && decision != SubmissionStatus.REVISION_REQUESTED)
            throw new IllegalArgumentException("Review decision must be APPROVED, REJECTED, or REVISION_REQUESTED");
        Objects.requireNonNull(now, "now is required");
        if (now.isBefore(updatedAt)) throw new IllegalArgumentException("Review time cannot precede updatedAt");
        String feedback = note == null ? "" : note.trim();
        if (decision == SubmissionStatus.REVISION_REQUESTED && feedback.isBlank())
            throw new IllegalArgumentException("Revision request must include actionable reviewer feedback");
        return new CrowdSubmission(id, tenantId, taskId, participantPartyId, evidenceDocumentIds, responseText,
                submittedAt, now, decision, feedback.isBlank() ? null : feedback,
                required(reviewerId, "reviewerPartyId"), revisionNumber);
    }

    /** Starts the next attempt on the same submission identity after a revision request. */
    public CrowdSubmission resubmit(List<String> replacementEvidenceDocumentIds, String replacementResponseText, Instant now) {
        if (status != SubmissionStatus.REVISION_REQUESTED)
            throw new IllegalStateException("Only a revision-requested submission can be resubmitted");
        Objects.requireNonNull(now, "now is required");
        if (now.isBefore(updatedAt)) throw new IllegalArgumentException("Resubmission time cannot precede the revision request");
        return new CrowdSubmission(id, tenantId, taskId, participantPartyId,
                replacementEvidenceDocumentIds, replacementResponseText, now, now,
                SubmissionStatus.SUBMITTED, null, null, Math.addExact(revisionNumber, 1));
    }

    public CrowdSubmission withdraw(Instant now) {
        if (status != SubmissionStatus.SUBMITTED && status != SubmissionStatus.REVISION_REQUESTED)
            throw new IllegalStateException("Submission cannot be withdrawn from " + status);
        Objects.requireNonNull(now, "now is required");
        if (now.isBefore(updatedAt)) throw new IllegalArgumentException("Withdrawal time cannot precede updatedAt");
        return new CrowdSubmission(id, tenantId, taskId, participantPartyId, evidenceDocumentIds, responseText,
                submittedAt, now, SubmissionStatus.WITHDRAWN, null, null, revisionNumber);
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}
