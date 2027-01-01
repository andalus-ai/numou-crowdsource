package tech.kayys.numou.crowdsource.runtime.quarkus;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.time.Instant;
import tech.kayys.numou.crowdsource.application.port.DisputePolicy;
import tech.kayys.numou.crowdsource.domain.CrowdSubmission;

@Alternative
@Priority(1)
@ApplicationScoped
public class TestDisputePolicy implements DisputePolicy {
    @Override public Instant appealDeadline(CrowdSubmission submission) {
        return submission.updatedAt().plusSeconds(7 * 24 * 3600L);
    }
    @Override public Instant resolutionDeadline(CrowdSubmission submission, Instant openedAt) {
        return openedAt.plusSeconds(3 * 24 * 3600L);
    }
}
