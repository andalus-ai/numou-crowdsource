package tech.kayys.numou.crowdsource.domain;

import static org.junit.jupiter.api.Assertions.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrowdTaskAssignmentTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private CrowdTaskAssignment claimed() {
        return new CrowdTaskAssignment(UUID.randomUUID(), TENANT, UUID.randomUUID(),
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

    @Test void participantCanReleaseOnlyAnUnsubmittedClaimAndRetryIsIdempotent() {
        CrowdTaskAssignment original = claimed();
        CrowdTaskAssignment released = original.release(NOW.plusSeconds(30));
        assertEquals(AssignmentStatus.RELEASED, released.status());
        assertEquals(NOW.plusSeconds(30), released.updatedAt());
        assertSame(released, released.release(NOW.plusSeconds(60)));
        assertThrows(IllegalStateException.class,
                () -> original.markSubmitted(NOW.plusSeconds(30)).release(NOW.plusSeconds(40)));
        assertThrows(IllegalStateException.class,
                () -> original.complete(NOW.plusSeconds(30)).release(NOW.plusSeconds(40)));
    }
}