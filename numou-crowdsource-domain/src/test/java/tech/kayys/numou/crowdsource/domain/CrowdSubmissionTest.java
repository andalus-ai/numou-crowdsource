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
        assertThrows(IllegalArgumentException.class, () -> new CrowdSubmission(UUID.randomUUID(), TENANT,
                UUID.randomUUID(), "participant-a", List.of(), "", SUBMITTED, SUBMITTED,
                SubmissionStatus.SUBMITTED, null, null));
    }
}
