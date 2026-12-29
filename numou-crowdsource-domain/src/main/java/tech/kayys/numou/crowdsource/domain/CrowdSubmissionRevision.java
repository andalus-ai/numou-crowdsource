package tech.kayys.numou.crowdsource.domain;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable snapshot of the participant-provided content for one submission attempt. */
public record CrowdSubmissionRevision(UUID id, TenantId tenantId, UUID submissionId,
        int revisionNumber, List<String> evidenceDocumentIds, String responseText, Instant submittedAt) {
    public CrowdSubmissionRevision {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(submissionId, "submissionId");
        if (revisionNumber < 1) throw new IllegalArgumentException("revisionNumber must be positive");
        evidenceDocumentIds = List.copyOf(Objects.requireNonNull(evidenceDocumentIds, "evidenceDocumentIds"));
        for (String documentId : evidenceDocumentIds) {
            if (documentId == null || documentId.isBlank())
                throw new IllegalArgumentException("evidenceDocumentId is required");
        }
        responseText = responseText == null ? "" : responseText.trim();
        if (evidenceDocumentIds.isEmpty() && responseText.isBlank())
            throw new IllegalArgumentException("Revision must contain text or evidence");
        Objects.requireNonNull(submittedAt, "submittedAt");
    }
}
