package tech.kayys.numou.crowdsource.application.port;

import io.smallrye.mutiny.Uni;
import java.time.Instant;
import tech.kayys.numou.crowdsource.domain.CrowdSubmissionDispute;

public interface DisputeResolutionOutbox {
    Uni<Void> appendOpened(CrowdSubmissionDispute dispute, Instant occurredAt);
    Uni<Void> appendWithdrawn(CrowdSubmissionDispute dispute, String actorPartyId, Instant occurredAt);
    Uni<Void> appendResolved(CrowdSubmissionDispute dispute, Instant occurredAt);
}
