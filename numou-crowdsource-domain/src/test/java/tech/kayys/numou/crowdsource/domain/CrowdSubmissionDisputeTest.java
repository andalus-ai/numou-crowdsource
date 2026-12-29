package tech.kayys.numou.crowdsource.domain;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

class CrowdSubmissionDisputeTest {
    private static final Instant OPENED = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private CrowdSubmissionDispute open() {
        return CrowdSubmissionDispute.open(UUID.randomUUID(), TENANT, UUID.randomUUID(), 2,
                "party-appellant", "party-original-reviewer", "The rejection overlooked attached evidence",
                List.of("document-appeal-1"), OPENED, OPENED.plusSeconds(86400));
    }

    @Test
    void opensAnAppealWithImmutableEvidenceReferencesAndDeadline() {
        CrowdSubmissionDispute dispute = open();
        assertEquals(DisputeStatus.OPEN, dispute.status());
        assertEquals(2, dispute.submissionRevision());
        assertEquals(List.of("document-appeal-1"), dispute.evidenceDocumentIds());
        assertEquals(OPENED.plusSeconds(86400), dispute.resolutionDeadline());
    }

    @Test
    void onlyAnIndependentAdjudicatorCanResolve() {
        CrowdSubmissionDispute dispute = open();
        assertThrows(IllegalArgumentException.class,
                () -> dispute.resolve("party-original-reviewer", DisputeOutcome.OVERTURNED,
                        "Review was incorrect", OPENED.plusSeconds(60)));
        assertThrows(IllegalArgumentException.class,
                () -> dispute.resolve("party-appellant", DisputeOutcome.OVERTURNED,
                        "Self adjudication", OPENED.plusSeconds(60)));

        CrowdSubmissionDispute resolved = dispute.resolve("party-independent-adjudicator",
                DisputeOutcome.OVERTURNED, "Evidence supports the appeal", OPENED.plusSeconds(60));
        assertEquals(DisputeStatus.RESOLVED, resolved.status());
        assertEquals(DisputeOutcome.OVERTURNED, resolved.outcome());
        assertEquals("party-independent-adjudicator", resolved.adjudicatorPartyId());
        assertEquals(DisputeStatus.OPEN, dispute.status(), "The original dispute snapshot remains unchanged");
    }

    @Test
    void overdueResolutionCanStillBeRecordedWithDeadlineVisible() {
        CrowdSubmissionDispute dispute = open();
        CrowdSubmissionDispute resolved = dispute.resolve("party-independent-adjudicator",
                DisputeOutcome.UPHELD, "Decision upheld after SLA", OPENED.plusSeconds(90000));
        assertEquals(DisputeOutcome.UPHELD, resolved.outcome());
        assertTrue(resolved.resolvedAt().isAfter(resolved.resolutionDeadline()));
    }

    @Test
    void onlyTheAppellantCanWithdrawAnUnassignedOpenDispute() {
        CrowdSubmissionDispute dispute = open();
        assertThrows(SecurityException.class, () -> dispute.withdraw("party-someone-else"));
        CrowdSubmissionDispute withdrawn = dispute.withdraw("party-appellant");
        assertEquals(DisputeStatus.WITHDRAWN, withdrawn.status());
        assertEquals(DisputeStatus.OPEN, dispute.status(), "The original snapshot remains unchanged");
        assertThrows(IllegalStateException.class, () -> withdrawn.withdraw("party-appellant"));
        assertThrows(IllegalStateException.class, () -> dispute.resolve("party-independent-adjudicator",
                DisputeOutcome.UPHELD, "Already withdrawn", OPENED.plusSeconds(30))
                .withdraw("party-appellant"));
    }

    @Test
    void rejectsInvalidAppealEvidenceAndResolution() {
        assertThrows(IllegalArgumentException.class, () -> CrowdSubmissionDispute.open(
                UUID.randomUUID(), TENANT, UUID.randomUUID(), 1, "appellant", "reviewer",
                "Appeal", List.of(" "), OPENED, OPENED.plusSeconds(10)));
        assertThrows(IllegalArgumentException.class, () -> CrowdSubmissionDispute.open(
                UUID.randomUUID(), TENANT, UUID.randomUUID(), 1, "appellant", "reviewer",
                "Appeal", List.of(), OPENED, OPENED));
        assertThrows(IllegalArgumentException.class, () -> open().resolve(
                "independent", DisputeOutcome.REMANDED, " ", OPENED.plusSeconds(1)));
    }
}
