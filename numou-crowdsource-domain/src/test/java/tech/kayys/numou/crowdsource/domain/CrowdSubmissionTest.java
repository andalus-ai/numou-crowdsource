package tech.kayys.numou.crowdsource.domain;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrowdSubmissionTest {
    private static final Instant SUBMITTED = Instant.parse("2026-01-01T00:00:00Z");
    private CrowdSubmission submission() {
        return new CrowdSubmission(UUID.randomUUID(), "tenant-a", UUID.randomUUID(), "participant-a",
                List.of("document-1"), "", SUBMITTED, SUBMITTED, SubmissionStatus.SUBMITTED, null, null);
    }
    @Test void reviewerDecisionRequiresReviewerAndCanBeWithdrawn() {
        CrowdSubmission approved = submission().review(SubmissionStatus.APPROVED, "Accepted", "reviewer-a", SUBMITTED.plusSeconds(1));
        assertEquals(SubmissionStatus.APPROVED, approved.status());
        assertEquals("reviewer-a", approved.reviewerPartyId());
        assertThrows(IllegalStateException.class, () -> approved.withdraw(SUBMITTED.plusSeconds(2)));
        assertEquals(SubmissionStatus.WITHDRAWN, submission().withdraw(SUBMITTED.plusSeconds(1)).status());
    }
    @Test void rejectsEmptyEvidenceAndText() {
        assertThrows(IllegalArgumentException.class, () -> new CrowdSubmission(UUID.randomUUID(), "tenant-a",
                UUID.randomUUID(), "participant-a", List.of(), "", SUBMITTED, SUBMITTED,
                SubmissionStatus.SUBMITTED, null, null));
    }
}
