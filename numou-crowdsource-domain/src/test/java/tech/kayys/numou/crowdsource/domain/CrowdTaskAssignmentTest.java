package tech.kayys.numou.crowdsource.domain;
import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
class CrowdTaskAssignmentTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private CrowdTaskAssignment claimed() {
        return new CrowdTaskAssignment(UUID.randomUUID(), "tenant-a", UUID.randomUUID(),
                "participant-a", "claim-123", NOW, NOW.plusSeconds(600), AssignmentStatus.CLAIMED, NOW);
    }
    @Test void followsClaimSubmissionCompletionLifecycle() {
        CrowdTaskAssignment submitted = claimed().markSubmitted(NOW.plusSeconds(30));
        assertEquals(AssignmentStatus.SUBMITTED, submitted.status());
        assertEquals(AssignmentStatus.COMPLETED, submitted.complete(NOW.plusSeconds(60)).status());
    }
    @Test void rejectsExpiredOrInvalidTransitions() {
        assertThrows(IllegalStateException.class, () -> claimed().markSubmitted(NOW.plusSeconds(601)));
        assertThrows(IllegalStateException.class, () -> claimed().complete(NOW.plusSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> claimed().release(NOW.minusSeconds(1)));
    }
}
