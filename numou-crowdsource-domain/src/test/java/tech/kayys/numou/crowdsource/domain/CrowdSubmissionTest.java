package tech.kayys.numou.crowdsource.domain;

import static org.junit.jupiter.api.Assertions.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrowdSubmissionTest {
    private static final Instant SUBMITTED = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private CrowdSubmission submission() {
        return new CrowdSubmission(UUID.randomUUID(), TENANT, UUID.randomUUID(), "participant-a",
                List.of("document-1"), "", SUBMITTED, SUBMITTED, SubmissionStatus.SUBMITTED, null, null, 1);
    }

    @Test void reviewerDecisionRequiresReviewerAndCanBeWithdrawn() {
        CrowdSubmission approved = submission().review(SubmissionStatus.APPROVED, "Accepted", "reviewer-a", SUBMITTED.plusSeconds(1));
        assertEquals(SubmissionStatus.APPROVED, approved.status());
        assertEquals("reviewer-a", approved.reviewerPartyId());
        assertThrows(IllegalStateException.class, () -> approved.withdraw(SUBMITTED.plusSeconds(2)));
        assertEquals(SubmissionStatus.WITHDRAWN, submission().withdraw(SUBMITTED.plusSeconds(1)).status());
    }

    @Test void rejectsEmptyEvidenceAndText() {
        assertThrows(IllegalArgumentException.class, () -> new CrowdSubmission(UUID.randomUUID(), TENANT,
                UUID.randomUUID(), "participant-a", List.of(), "", SUBMITTED, SUBMITTED,
                SubmissionStatus.SUBMITTED, null, null, 1));
    }

    @Test void resubmissionCreatesNextRevisionAndClearsCurrentReviewFields() {
        CrowdSubmission revisionRequested = submission().review(SubmissionStatus.REVISION_REQUESTED,
                "Please attach the signed report", "reviewer-a", SUBMITTED.plusSeconds(10));
        CrowdSubmission revised = revisionRequested.resubmit(List.of("document-2"), "Updated response",
                SUBMITTED.plusSeconds(20));
        assertEquals(revisionRequested.id(), revised.id());
        assertEquals(2, revised.revisionNumber());
        assertEquals(List.of("document-2"), revised.evidenceDocumentIds());
        assertEquals("Updated response", revised.responseText());
        assertEquals(SubmissionStatus.SUBMITTED, revised.status());
        assertNull(revised.reviewNote());
        assertNull(revised.reviewerPartyId());
        assertEquals(SUBMITTED.plusSeconds(20), revised.submittedAt());
        assertThrows(IllegalStateException.class, () -> revised.resubmit(List.of("document-3"), "", SUBMITTED.plusSeconds(30)));
    }

    @Test void revisionRequestRequiresActionableFeedbackAndCannotBeReviewedAgainBeforeResubmission() {
        assertThrows(IllegalArgumentException.class,
                () -> submission().review(SubmissionStatus.REVISION_REQUESTED, " ", "reviewer-a", SUBMITTED.plusSeconds(1)));
        CrowdSubmission needsRevision = submission().review(SubmissionStatus.REVISION_REQUESTED,
                "Add evidence", "reviewer-a", SUBMITTED.plusSeconds(1));
        assertThrows(IllegalStateException.class,
                () -> needsRevision.review(SubmissionStatus.APPROVED, "ok", "reviewer-b", SUBMITTED.plusSeconds(2)));
        assertThrows(IllegalArgumentException.class,
                () -> needsRevision.resubmit(List.of(), " ", SUBMITTED.plusSeconds(2)));
    }
}
